//! High-performance off-heap undo/redo delta history manager.
//!
//! Stores compressed sub-tile patches and layer lifecycle events outside the
//! Android ART JVM garbage-collected heap, eliminating memory fragmentation
//! and GC pauses during prolonged creative painting sessions.

use std::collections::VecDeque;

#[derive(Clone, Debug, PartialEq)]
pub struct TileDelta {
    pub layer_id: i64,
    pub tx: i32,
    pub ty: i32,
    pub min_x: i32,
    pub min_y: i32,
    pub width: i32,
    pub height: i32,
    pub before_patch: Option<Vec<u8>>,
    pub after_patch: Option<Vec<u8>>,
}

impl TileDelta {
    pub fn is_sub_tile(&self) -> bool {
        self.width < crate::constants::TILE_SIZE as i32 || self.height < crate::constants::TILE_SIZE as i32
    }

    pub fn memory_bytes(&self) -> usize {
        let before_len = self.before_patch.as_ref().map(|b| b.len()).unwrap_or(0);
        let after_len = self.after_patch.as_ref().map(|a| a.len()).unwrap_or(0);
        std::mem::size_of::<Self>() + before_len + after_len
    }
}

#[derive(Clone, Debug)]
pub enum HistoryCommand {
    // The snapshots stay on the Kotlin side. This entry owns their place in history.
    GroupChange,
    Stroke(Vec<TileDelta>),
    AddLayer {
        layer_id: i64,
        name: String,
        opacity: f32,
        is_visible: bool,
        storage_index: i32,
        active_layer_id_before: i64,
    },
    DeleteLayer {
        layer_id: i64,
        name: String,
        opacity: f32,
        is_visible: bool,
        storage_index: i32,
        active_layer_id_before: i64,
        tiles_snapshot: Vec<(i32, i32, Vec<u8>)>,
    },
    MergeDown {
        source_layer_id: i64,
        source_name: String,
        source_opacity: f32,
        source_is_visible: bool,
        source_storage_index: i32,
        source_tiles_snapshot: Vec<(i32, i32, Vec<u8>)>,
        target_layer_id: i64,
        target_opacity_before: f32,
        target_is_visible_before: bool,
        active_layer_id_before: i64,
        target_deltas: Vec<TileDelta>,
    },
}

impl HistoryCommand {
    fn command_type(&self) -> i32 {
        match self {
            Self::Stroke(_) => 1,
            Self::AddLayer { .. } => 2,
            Self::DeleteLayer { .. } => 3,
            Self::MergeDown { .. } => 4,
            Self::GroupChange => 5,
        }
    }

    pub fn memory_bytes(&self) -> usize {
        match self {
            Self::GroupChange => std::mem::size_of::<Self>(),
            Self::Stroke(deltas) => {
                deltas.iter().map(|d| d.memory_bytes()).sum::<usize>() + std::mem::size_of::<Self>()
            }
            Self::AddLayer { name, .. } => {
                name.len() + std::mem::size_of::<Self>()
            }
            Self::DeleteLayer { name, tiles_snapshot, .. } => {
                let snap_bytes: usize = tiles_snapshot.iter().map(|(_, _, b)| b.len()).sum();
                name.len() + snap_bytes + std::mem::size_of::<Self>()
            }
            Self::MergeDown { source_name, source_tiles_snapshot, target_deltas, .. } => {
                let snap_bytes: usize = source_tiles_snapshot.iter().map(|(_, _, b)| b.len()).sum();
                let delta_bytes: usize = target_deltas.iter().map(|d| d.memory_bytes()).sum();
                source_name.len() + snap_bytes + delta_bytes + std::mem::size_of::<Self>()
            }
        }
    }
}

/// Composites a premultiplied RGBA8 source tile over a premultiplied RGBA8 destination tile.
/// Effective opacity factors (`0.0..=1.0`) are baked into both layers so the merged result
/// can be displayed at opacity `1.0` without changing rendered appearance.
pub fn composite_premultiplied_tile_over(
    dst_rgba: &mut [u8],
    src_rgba: &[u8],
    dst_opacity: f32,
    src_opacity: f32,
) {
    let dst_scale = dst_opacity.clamp(0.0, 1.0);
    let src_scale = src_opacity.clamp(0.0, 1.0);
    let pixel_count = dst_rgba.len().min(src_rgba.len()) / 4;

    for i in 0..pixel_count {
        let base = i * 4;
        let sr = (src_rgba[base] as f32) * src_scale;
        let sg = (src_rgba[base + 1] as f32) * src_scale;
        let sb = (src_rgba[base + 2] as f32) * src_scale;
        let sa = (src_rgba[base + 3] as f32) * src_scale;

        let inv_sa = 1.0 - (sa / 255.0).clamp(0.0, 1.0);
        let dr = (dst_rgba[base] as f32) * dst_scale;
        let dg = (dst_rgba[base + 1] as f32) * dst_scale;
        let db = (dst_rgba[base + 2] as f32) * dst_scale;
        let da = (dst_rgba[base + 3] as f32) * dst_scale;

        dst_rgba[base] = (sr + dr * inv_sa).round().clamp(0.0, 255.0) as u8;
        dst_rgba[base + 1] = (sg + dg * inv_sa).round().clamp(0.0, 255.0) as u8;
        dst_rgba[base + 2] = (sb + db * inv_sa).round().clamp(0.0, 255.0) as u8;
        dst_rgba[base + 3] = (sa + da * inv_sa).round().clamp(0.0, 255.0) as u8;
    }
}

pub struct HistoryManager {
    max_history_size: usize,
    undo_stack: VecDeque<HistoryCommand>,
    redo_stack: VecDeque<HistoryCommand>,
}

impl HistoryManager {
    pub fn new(max_history_size: usize) -> Self {
        Self {
            max_history_size,
            undo_stack: VecDeque::with_capacity(max_history_size),
            redo_stack: VecDeque::new(),
        }
    }

    pub fn can_undo(&self) -> bool {
        !self.undo_stack.is_empty()
    }

    pub fn can_redo(&self) -> bool {
        !self.redo_stack.is_empty()
    }

    pub fn undo_count(&self) -> usize {
        self.undo_stack.len()
    }

    pub fn redo_count(&self) -> usize {
        self.redo_stack.len()
    }

    fn push_command(&mut self, command: HistoryCommand) {
        self.redo_stack.clear();
        self.undo_stack.push_back(command);
        while self.undo_stack.len() > self.max_history_size {
            self.undo_stack.pop_front();
        }
    }

    pub fn push_group_change(&mut self) {
        self.push_command(HistoryCommand::GroupChange);
    }

    pub fn push_stroke(&mut self, deltas: Vec<TileDelta>) {
        if !deltas.is_empty() {
            self.push_command(HistoryCommand::Stroke(deltas));
        }
    }

    pub fn begin_stroke(&mut self) {
        self.push_command(HistoryCommand::Stroke(Vec::new()));
    }

    pub fn append_stroke_delta(&mut self, delta: TileDelta) {
        if let Some(HistoryCommand::Stroke(deltas)) = self.undo_stack.back_mut() {
            deltas.push(delta);
        }
    }

    pub fn peek_undo_stroke(&self) -> Option<&Vec<TileDelta>> {
        match self.undo_stack.back() {
            Some(HistoryCommand::Stroke(deltas)) => Some(deltas),
            Some(HistoryCommand::MergeDown { target_deltas, .. }) => Some(target_deltas),
            _ => None,
        }
    }

    pub fn peek_redo_stroke(&self) -> Option<&Vec<TileDelta>> {
        match self.redo_stack.back() {
            Some(HistoryCommand::Stroke(deltas)) => Some(deltas),
            Some(HistoryCommand::MergeDown { target_deltas, .. }) => Some(target_deltas),
            _ => None,
        }
    }

    pub fn commit_undo(&mut self) -> bool {
        if let Some(cmd) = self.undo_stack.pop_back() {
            self.redo_stack.push_back(cmd);
            true
        } else {
            false
        }
    }

    pub fn commit_redo(&mut self) -> bool {
        if let Some(cmd) = self.redo_stack.pop_back() {
            self.undo_stack.push_back(cmd);
            true
        } else {
            false
        }
    }

    /// Decompresses and applies either before_patch (for undo) or after_patch (for redo)
    /// directly to a 512x512 tile buffer.
    pub fn apply_delta_to_slice(delta: &TileDelta, is_undo: bool, target_slice: &mut [u8]) -> Result<bool, String> {
        let patch = if is_undo {
            &delta.before_patch
        } else {
            &delta.after_patch
        };

        if let Some(compressed) = patch {
            if compressed.is_empty() {
                target_slice.fill(0);
                return Ok(true);
            }

            if delta.is_sub_tile() {
                let rect = crate::sub_tile::Rect {
                    min_x: delta.min_x as usize,
                    min_y: delta.min_y as usize,
                    width: delta.width as usize,
                    height: delta.height as usize,
                };
                crate::sub_tile::apply_sub_tile_patch(target_slice, compressed, rect)?;
            } else {
                crate::compression::decompress_tile_to_slice(compressed, target_slice)?;
            }
            Ok(true)
        } else {
            target_slice.fill(0);
            Ok(false)
        }
    }

    pub fn push_add_layer(
        &mut self,
        layer_id: i64,
        name: String,
        opacity: f32,
        is_visible: bool,
        storage_index: i32,
        active_layer_id_before: i64,
    ) {
        self.push_command(HistoryCommand::AddLayer {
            layer_id,
            name,
            opacity,
            is_visible,
            storage_index,
            active_layer_id_before,
        });
    }

    pub fn push_delete_layer(
        &mut self,
        layer_id: i64,
        name: String,
        opacity: f32,
        is_visible: bool,
        storage_index: i32,
        active_layer_id_before: i64,
        tiles_snapshot: Vec<(i32, i32, Vec<u8>)>,
    ) {
        self.push_command(HistoryCommand::DeleteLayer {
            layer_id,
            name,
            opacity,
            is_visible,
            storage_index,
            active_layer_id_before,
            tiles_snapshot,
        });
    }

    pub fn append_delete_layer_tile(&mut self, tx: i32, ty: i32, tile_bytes: Vec<u8>) {
        match self.undo_stack.back_mut() {
            Some(HistoryCommand::DeleteLayer { tiles_snapshot, .. }) => {
                tiles_snapshot.push((tx, ty, tile_bytes));
            }
            Some(HistoryCommand::MergeDown { source_tiles_snapshot, .. }) => {
                source_tiles_snapshot.push((tx, ty, tile_bytes));
            }
            _ => {}
        }
    }

    pub fn push_merge_down(
        &mut self,
        source_layer_id: i64,
        source_name: String,
        source_opacity: f32,
        source_is_visible: bool,
        source_storage_index: i32,
        target_layer_id: i64,
        target_opacity_before: f32,
        target_is_visible_before: bool,
        active_layer_id_before: i64,
    ) {
        self.push_command(HistoryCommand::MergeDown {
            source_layer_id,
            source_name,
            source_opacity,
            source_is_visible,
            source_storage_index,
            source_tiles_snapshot: Vec::new(),
            target_layer_id,
            target_opacity_before,
            target_is_visible_before,
            active_layer_id_before,
            target_deltas: Vec::new(),
        });
    }

    pub fn append_merge_down_target_delta(&mut self, delta: TileDelta) {
        if let Some(HistoryCommand::MergeDown { target_deltas, .. }) = self.undo_stack.back_mut() {
            target_deltas.push(delta);
        }
    }

    pub fn peek_undo_merge_target_meta(&self) -> Option<(i64, f32, bool)> {
        match self.undo_stack.back() {
            Some(HistoryCommand::MergeDown {
                target_layer_id,
                target_opacity_before,
                target_is_visible_before,
                ..
            }) => Some((*target_layer_id, *target_opacity_before, *target_is_visible_before)),
            _ => None,
        }
    }

    pub fn peek_redo_merge_target_meta(&self) -> Option<(i64, f32, bool)> {
        match self.redo_stack.back() {
            Some(HistoryCommand::MergeDown {
                target_layer_id,
                target_opacity_before,
                target_is_visible_before,
                ..
            }) => Some((*target_layer_id, *target_opacity_before, *target_is_visible_before)),
            _ => None,
        }
    }

    pub fn undo_delete_layer_tiles_count(&self) -> usize {
        self.peek_undo_delete_layer_tiles().map(|v| v.len()).unwrap_or(0)
    }

    pub fn undo_delete_layer_tile_at(&self, index: usize) -> Option<(i32, i32, &[u8])> {
        self.peek_undo_delete_layer_tiles().and_then(|v| v.get(index)).map(|(tx, ty, bytes)| (*tx, *ty, bytes.as_slice()))
    }

    pub fn pop_undo(&mut self) -> Option<HistoryCommand> {
        let cmd = self.undo_stack.pop_back()?;
        self.redo_stack.push_back(cmd.clone());
        Some(cmd)
    }

    pub fn pop_redo(&mut self) -> Option<HistoryCommand> {
        let cmd = self.redo_stack.pop_back()?;
        self.undo_stack.push_back(cmd.clone());
        Some(cmd)
    }

    pub fn clear(&mut self) {
        self.undo_stack.clear();
        self.redo_stack.clear();
    }

    pub fn peek_undo_command_type(&self) -> i32 {
        self.undo_stack.back().map_or(0, HistoryCommand::command_type)
    }

    pub fn peek_redo_command_type(&self) -> i32 {
        self.redo_stack.back().map_or(0, HistoryCommand::command_type)
    }

    pub fn peek_undo_layer_meta(&self) -> Option<(i64, String, f32, bool, i32, i64)> {
        match self.undo_stack.back() {
            Some(HistoryCommand::AddLayer { layer_id, name, opacity, is_visible, storage_index, active_layer_id_before }) => {
                Some((*layer_id, name.clone(), *opacity, *is_visible, *storage_index, *active_layer_id_before))
            }
            Some(HistoryCommand::DeleteLayer { layer_id, name, opacity, is_visible, storage_index, active_layer_id_before, .. }) => {
                Some((*layer_id, name.clone(), *opacity, *is_visible, *storage_index, *active_layer_id_before))
            }
            Some(HistoryCommand::MergeDown { source_layer_id, source_name, source_opacity, source_is_visible, source_storage_index, active_layer_id_before, .. }) => {
                Some((*source_layer_id, source_name.clone(), *source_opacity, *source_is_visible, *source_storage_index, *active_layer_id_before))
            }
            _ => None,
        }
    }

    pub fn peek_redo_layer_meta(&self) -> Option<(i64, String, f32, bool, i32, i64)> {
        match self.redo_stack.back() {
            Some(HistoryCommand::AddLayer { layer_id, name, opacity, is_visible, storage_index, active_layer_id_before }) => {
                Some((*layer_id, name.clone(), *opacity, *is_visible, *storage_index, *active_layer_id_before))
            }
            Some(HistoryCommand::DeleteLayer { layer_id, name, opacity, is_visible, storage_index, active_layer_id_before, .. }) => {
                Some((*layer_id, name.clone(), *opacity, *is_visible, *storage_index, *active_layer_id_before))
            }
            Some(HistoryCommand::MergeDown { source_layer_id, source_name, source_opacity, source_is_visible, source_storage_index, active_layer_id_before, .. }) => {
                Some((*source_layer_id, source_name.clone(), *source_opacity, *source_is_visible, *source_storage_index, *active_layer_id_before))
            }
            _ => None,
        }
    }

    pub fn peek_undo_delete_layer_tiles(&self) -> Option<&Vec<(i32, i32, Vec<u8>)>> {
        match self.undo_stack.back() {
            Some(HistoryCommand::DeleteLayer { tiles_snapshot, .. }) => Some(tiles_snapshot),
            Some(HistoryCommand::MergeDown { source_tiles_snapshot, .. }) => Some(source_tiles_snapshot),
            _ => None,
        }
    }

    pub fn peek_redo_delete_layer_tiles(&self) -> Option<&Vec<(i32, i32, Vec<u8>)>> {
        match self.redo_stack.back() {
            Some(HistoryCommand::DeleteLayer { tiles_snapshot, .. }) => Some(tiles_snapshot),
            Some(HistoryCommand::MergeDown { source_tiles_snapshot, .. }) => Some(source_tiles_snapshot),
            _ => None,
        }
    }

    pub fn total_memory_bytes(&self) -> usize {
        let u: usize = self.undo_stack.iter().map(|c| c.memory_bytes()).sum();
        let r: usize = self.redo_stack.iter().map(|c| c.memory_bytes()).sum();
        u + r
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn group_changes_drop_abandoned_tiles_and_share_the_command_limit() {
        let mut history = HistoryManager::new(2);
        history.push_add_layer(2, "Paint".into(), 1.0, true, 1, 1);
        history.push_delete_layer(2, "Paint".into(), 1.0, true, 1, 2, vec![(0, 0, vec![7; 4096])]);
        assert!(history.commit_undo());
        assert!(history.total_memory_bytes() >= 4096);
        history.push_group_change();
        assert!(!history.can_redo());
        assert!(history.total_memory_bytes() < 4096);
        history.push_group_change();
        assert_eq!(history.undo_count(), 2);
        assert!(history.commit_undo());
        assert_eq!(history.peek_undo_command_type(), 5);
        assert_eq!(history.peek_redo_command_type(), 5);
        assert!(history.commit_undo());
        assert!(!history.can_undo());
    }

    #[test]
    fn test_history_push_and_undo_redo_stroke() {
        let mut history = HistoryManager::new(5);
        assert!(!history.can_undo());
        assert!(!history.can_redo());

        let delta1 = TileDelta {
            layer_id: 1,
            tx: 0,
            ty: 0,
            min_x: 10,
            min_y: 20,
            width: 50,
            height: 30,
            before_patch: Some(vec![1, 2, 3]),
            after_patch: Some(vec![4, 5, 6]),
        };
        assert!(delta1.is_sub_tile());

        history.push_stroke(vec![delta1.clone()]);
        assert!(history.can_undo());
        assert!(!history.can_redo());
        assert_eq!(history.undo_count(), 1);

        // Undo
        let undone = history.pop_undo();
        assert!(undone.is_some());
        if let Some(HistoryCommand::Stroke(deltas)) = undone {
            assert_eq!(deltas.len(), 1);
            assert_eq!(deltas[0].tx, 0);
            assert_eq!(deltas[0].width, 50);
        } else {
            panic!("Expected stroke command");
        }
        assert!(!history.can_undo());
        assert!(history.can_redo());

        // Redo
        let redone = history.pop_redo();
        assert!(redone.is_some());
        assert!(history.can_undo());
        assert!(!history.can_redo());
    }

    #[test]
    fn test_history_max_capacity_trimming() {
        let mut history = HistoryManager::new(3);

        for i in 0..5 {
            let delta = TileDelta {
                layer_id: 1,
                tx: i,
                ty: 0,
                min_x: 0,
                min_y: 0,
                width: 512,
                height: 512,
                before_patch: None,
                after_patch: Some(vec![i as u8; 100]),
            };
            history.push_stroke(vec![delta]);
        }

        assert_eq!(history.undo_count(), 3);
        assert!(history.total_memory_bytes() > 0);
    }

    #[test]
    fn test_history_push_and_undo_redo_add_layer() {
        let mut history = HistoryManager::new(5);
        history.push_add_layer(2, "Layer 2".to_string(), 0.8, true, 1, 1);
        assert!(history.can_undo());
        assert_eq!(history.peek_undo_command_type(), 2);

        let meta = history.peek_undo_layer_meta().unwrap();
        assert_eq!(meta.0, 2);
        assert_eq!(meta.1, "Layer 2");
        assert_eq!(meta.4, 1);
        assert_eq!(meta.5, 1);

        assert!(history.commit_undo());
        assert!(!history.can_undo());
        assert!(history.can_redo());
        assert_eq!(history.peek_redo_command_type(), 2);

        let redo_meta = history.peek_redo_layer_meta().unwrap();
        assert_eq!(redo_meta.0, 2);
        assert_eq!(redo_meta.1, "Layer 2");

        assert!(history.commit_redo());
        assert!(history.can_undo());
        assert!(!history.can_redo());
    }

    #[test]
    fn test_history_push_and_undo_redo_delete_layer() {
        let mut history = HistoryManager::new(5);
        history.push_delete_layer(3, "Layer 3".to_string(), 1.0, true, 2, 1, Vec::new());
        history.append_delete_layer_tile(0, 0, vec![10, 20, 30]);
        history.append_delete_layer_tile(1, 0, vec![40, 50, 60]);

        assert!(history.can_undo());
        assert_eq!(history.peek_undo_command_type(), 3);
        assert_eq!(history.undo_delete_layer_tiles_count(), 2);

        let t0 = history.undo_delete_layer_tile_at(0).unwrap();
        assert_eq!(t0.0, 0);
        assert_eq!(t0.1, 0);
        assert_eq!(t0.2, &[10, 20, 30]);

        let t1 = history.undo_delete_layer_tile_at(1).unwrap();
        assert_eq!(t1.0, 1);
        assert_eq!(t1.1, 0);
        assert_eq!(t1.2, &[40, 50, 60]);

        assert!(history.commit_undo());
        assert!(!history.can_undo());
        assert!(history.can_redo());
        assert_eq!(history.peek_redo_command_type(), 3);

        assert!(history.commit_redo());
        assert!(history.can_undo());
        assert!(!history.can_redo());
    }

    #[test]
    fn test_incremental_stroke_and_apply_delta() {
        let mut history = HistoryManager::new(5);
        history.begin_stroke();

        let patch_before = crate::compression::compress_tile(&vec![0xAA; 50 * 50 * 4]).unwrap();
        let patch_after = crate::compression::compress_tile(&vec![0xBB; 50 * 50 * 4]).unwrap();

        let delta = TileDelta {
            layer_id: 1,
            tx: 0,
            ty: 0,
            min_x: 0,
            min_y: 0,
            width: 50,
            height: 50,
            before_patch: Some(patch_before),
            after_patch: Some(patch_after),
        };
        history.append_stroke_delta(delta);

        assert!(history.can_undo());
        let peeked = history.peek_undo_stroke();
        assert!(peeked.is_some());
        assert_eq!(peeked.unwrap().len(), 1);

        let mut target = vec![0u8; crate::constants::TILE_BYTES];
        let has_content = HistoryManager::apply_delta_to_slice(&peeked.unwrap()[0], true, &mut target).unwrap();
        assert!(has_content);
        assert_eq!(target[0], 0xAA);

        let committed = history.commit_undo();
        assert!(committed);
        assert!(!history.can_undo());
        assert!(history.can_redo());
    }

    #[test]
    fn test_merge_down_history_and_premul_composite() {
        let mut dst = [0u8, 0, 255, 255]; // Opaque blue
        let src = [200u8, 0, 0, 255]; // Red at 1.0 opacity -> with 0.5 opacity -> src=(100,0,0,128)
        composite_premultiplied_tile_over(&mut dst, &src, 1.0, 0.5);
        assert!((dst[0] as i32 - 100).abs() <= 2);
        assert_eq!(dst[1], 0);
        assert!((dst[2] as i32 - 127).abs() <= 2);
        assert_eq!(dst[3], 255);

        let mut history = HistoryManager::new(5);
        history.push_merge_down(11, "Top".into(), 0.5, true, 1, 10, 0.8, true, 11);
        history.append_delete_layer_tile(0, 0, vec![1, 2]);
        history.append_merge_down_target_delta(TileDelta {
            layer_id: 10,
            tx: 0,
            ty: 0,
            min_x: 0,
            min_y: 0,
            width: 512,
            height: 512,
            before_patch: None,
            after_patch: Some(vec![3, 4]),
        });

        assert_eq!(history.peek_undo_command_type(), 4);
        assert_eq!(history.peek_undo_merge_target_meta(), Some((10, 0.8, true)));
        assert_eq!(history.undo_delete_layer_tiles_count(), 1);
        assert_eq!(history.peek_undo_stroke().map(|v| v.len()), Some(1));

        assert!(history.commit_undo());
        assert_eq!(history.peek_redo_command_type(), 4);
        assert_eq!(history.peek_redo_merge_target_meta(), Some((10, 0.8, true)));
    }
}

//! High-performance native brush engine and stroke interpolation for Milton.
//!
//! Provides sub-pixel equidistant dab spacing, rate-invariant lazy brush stabilization,
//! and cubic Bezier pressure/opacity response curves with Newton-Raphson solvers.

use std::collections::HashMap;

pub const STRIDE_FLOATS: usize = 12;
pub const STRIDE_BYTES: usize = STRIDE_FLOATS * 4;

/// Cubic Bezier response curve for pressure, velocity, and tilt dynamics.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct BezierCurve {
    pub cp1x: f32,
    pub cp1y: f32,
    pub cp2x: f32,
    pub cp2y: f32,
    pub min_percent: f32,
    pub max_percent: f32,
}

impl Default for BezierCurve {
    fn default() -> Self {
        Self {
            cp1x: 0.85,
            cp1y: 0.52,
            cp2x: 0.58,
            cp2y: 0.77,
            min_percent: 0.0,
            max_percent: 1.0,
        }
    }
}

impl BezierCurve {
    pub fn neutral() -> Self {
        Self {
            cp1x: 0.33,
            cp1y: 0.33,
            cp2x: 0.67,
            cp2y: 0.67,
            min_percent: 1.0,
            max_percent: 1.0,
        }
    }

    pub fn new(cp1x: f32, cp1y: f32, cp2x: f32, cp2y: f32, min_percent: f32, max_percent: f32) -> Self {
        Self {
            cp1x,
            cp1y,
            cp2x,
            cp2y,
            min_percent: min_percent.clamp(0.0, 1.0),
            max_percent: max_percent.clamp(0.0, 1.0),
        }
    }

    /// Maps raw pressure [0.0, 1.0] through the cubic Bezier curve defined by (0,0), cp1, cp2, (1,1)
    /// into a normalized [0.0, 1.0] range without applying min_percent / max_percent scaling.
    pub fn solve_normalized_y(&self, raw_pressure: f32) -> f32 {
        let clamped = raw_pressure.clamp(0.0, 1.0);
        if clamped <= 0.0 {
            return 0.0;
        }
        if clamped >= 1.0 {
            return 1.0;
        }

        let mut t = clamped;
        for _ in 0..8 {
            let one_minus_t = 1.0 - t;
            let current_x = 3.0 * one_minus_t * one_minus_t * t * self.cp1x
                + 3.0 * one_minus_t * t * t * self.cp2x
                + t * t * t;
            let error = current_x - clamped;
            if error.abs() < 1e-4 {
                break;
            }
            let dxdt = 3.0 * one_minus_t * one_minus_t * self.cp1x
                + 6.0 * one_minus_t * t * (self.cp2x - self.cp1x)
                + 3.0 * t * t * (1.0 - self.cp2x);
            if dxdt.abs() < 1e-5 {
                break;
            }
            t -= error / dxdt;
            t = t.clamp(0.0, 1.0);
        }

        let one_minus_t = 1.0 - t;
        let normalized_y = 3.0 * one_minus_t * one_minus_t * t * self.cp1y
            + 3.0 * one_minus_t * t * t * self.cp2y
            + t * t * t;
        normalized_y.clamp(0.0, 1.0)
    }

    /// Maps raw pressure [0.0, 1.0] through the cubic Bezier curve, scaled between [min_percent, max_percent].
    pub fn solve_y(&self, raw_pressure: f32) -> f32 {
        let min_p = self.min_percent.clamp(0.0, 1.0);
        let max_p = self.max_percent.clamp(0.0, 1.0);
        let clamped_y = self.solve_normalized_y(raw_pressure);
        (min_p + (max_p - min_p) * clamped_y).clamp(0.0, 1.0)
    }
}

#[derive(Clone, Debug)]
pub struct BrushProperties {
    pub size: f32,
    pub opacity: f32,
    pub color_rgb: i32,
    pub spacing: f32,
    pub hardness: f32,
    pub tilt: f32,
    pub flow: f32,
    pub min_radius: f32,
    pub is_eraser: bool,
    pub brush_mode: i32,
    pub stabilizer: f32,
    pub size_curve: BezierCurve,
    pub size_velocity_curve: BezierCurve,
    pub opacity_curve: BezierCurve,
    pub opacity_velocity_curve: BezierCurve,
    pub hardness_curve: BezierCurve,
    pub hardness_velocity_curve: BezierCurve,
    pub flow_curve: BezierCurve,
    pub flow_velocity_curve: BezierCurve,
    pub tilt_curve: BezierCurve,
}

impl Default for BrushProperties {
    fn default() -> Self {
        Self {
            size: 6.0,
            opacity: 1.0,
            color_rgb: 0xFF1A1A1A_u32 as i32,
            spacing: 0.12,
            hardness: 0.85,
            tilt: 0.0,
            flow: 1.0,
            min_radius: 1.2,
            is_eraser: false,
            brush_mode: 0,
            stabilizer: 0.0,
            size_curve: BezierCurve::default(),
            size_velocity_curve: BezierCurve::neutral(),
            opacity_curve: BezierCurve::default(),
            opacity_velocity_curve: BezierCurve::neutral(),
            hardness_curve: BezierCurve::neutral(),
            hardness_velocity_curve: BezierCurve::neutral(),
            flow_curve: BezierCurve::neutral(),
            flow_velocity_curve: BezierCurve::neutral(),
            tilt_curve: BezierCurve::default(),
        }
    }
}

#[derive(Clone, Copy, Debug)]
struct TrailSample {
    x: f32,
    y: f32,
    raw_p: f32,
    tilt: f32,
    vel_norm: f32,
}

#[derive(Clone, Copy, Debug)]
struct TipState {
    size_p: f32,
    alpha: f32,
    hardness: f32,
    flow: f32,
    raw_p: f32,
    tilt: f32,
    tilt_scale: f32,
}

pub struct BrushEngine {
    pub properties: BrushProperties,
    pub viewport_zoom: f32,
    last_x: f32,
    last_y: f32,
    raw_last_x: f32,
    raw_last_y: f32,
    micro_x: f32,
    micro_y: f32,
    raw_last_raw_p: f32,
    raw_last_tilt: f32,
    last_event_time_millis: i64,
    last_size_p: f32,
    last_alpha: f32,
    last_hardness: f32,
    last_flow: f32,
    last_raw_p: f32,
    last_velocity_norm: f32,
    last_tilt: f32,
    last_tilt_scale: f32,
    distance_from_last_dab: f32,
    total_arc_length: f32,
    raw_vel_x: f32,
    raw_vel_y: f32,
    is_stroke_active: bool,
    current_stroke_id: i64,
    tan_x: f32,
    tan_y: f32,
    has_prev_tangent: bool,
    raw_trail: Vec<TrailSample>,
    trail_cursor: usize,
}

impl BrushEngine {
    pub fn new(properties: BrushProperties) -> Self {
        Self {
            properties,
            viewport_zoom: 1.0,
            last_x: 0.0,
            last_y: 0.0,
            raw_last_x: 0.0,
            raw_last_y: 0.0,
            micro_x: 0.0,
            micro_y: 0.0,
            raw_last_raw_p: 0.5,
            raw_last_tilt: 0.0,
            last_event_time_millis: -1,
            last_size_p: 0.5,
            last_alpha: 1.0,
            last_hardness: 0.85,
            last_flow: 1.0,
            last_raw_p: 0.5,
            last_velocity_norm: 0.0,
            last_tilt: 0.0,
            last_tilt_scale: 1.0,
            distance_from_last_dab: 0.0,
            total_arc_length: 0.0,
            raw_vel_x: 0.0,
            raw_vel_y: 0.0,
            is_stroke_active: false,
            current_stroke_id: 0,
            tan_x: 0.0,
            tan_y: 0.0,
            has_prev_tangent: false,
            raw_trail: Vec::with_capacity(64),
            trail_cursor: 0,
        }
    }

    #[inline]
    fn compute_alpha(&self, norm_y: f32) -> f32 {
        let max_alpha = (self.properties.opacity * self.properties.opacity_curve.max_percent.clamp(0.0, 1.0)).clamp(0.001, 1.0);
        let min_alpha = self.properties.opacity_curve.min_percent.clamp(0.0, 1.0).min(max_alpha);
        (min_alpha + (max_alpha - min_alpha) * norm_y).clamp(0.001, 1.0)
    }

    #[inline]
    fn evaluate_dynamics(&self, raw_p: f32, vel_norm: f32) -> (f32, f32, f32, f32) {
        let size_p = self.properties.size_curve.solve_y(raw_p);
        let size_v = self.properties.size_velocity_curve.solve_y(vel_norm);
        let eff_size = (size_p * size_v).clamp(0.0, 1.0);

        let norm_op_y = self.properties.opacity_curve.solve_normalized_y(raw_p);
        let op_v = self.properties.opacity_velocity_curve.solve_y(vel_norm);
        let eff_alpha = (self.compute_alpha(norm_op_y) * op_v).clamp(0.001, 1.0);

        let hard_p = self.properties.hardness_curve.solve_y(raw_p);
        let hard_v = self.properties.hardness_velocity_curve.solve_y(vel_norm);
        let eff_hardness = (self.properties.hardness * hard_p * hard_v).clamp(0.01, 0.99);

        let eff_flow = if self.properties.brush_mode == 1 {
            let flow_p = self.properties.flow_curve.solve_y(raw_p);
            let flow_v = self.properties.flow_velocity_curve.solve_y(vel_norm);
            (self.properties.flow * flow_p * flow_v).clamp(0.0, 1.0)
        } else {
            1.0
        };

        (eff_size, eff_alpha, eff_hardness, eff_flow)
    }

    #[inline]
    pub fn compute_tilt_scale(&self, tilt: f32) -> f32 {
        if self.properties.brush_mode_is_tilt() && self.properties.tilt > 0.001 {
            let tilt_response = self.properties.tilt_curve.solve_y(tilt.clamp(0.0, 1.0));
            1.0 + tilt_response * (self.properties.tilt * 3.5)
        } else {
            1.0
        }
    }

    #[inline]
    fn push_dab_to_slice(
        out_slice: &mut [f32],
        offset: usize,
        x: f32,
        y: f32,
        radius: f32,
        alpha: f32,
        color_rgb: i32,
        hardness: f32,
        brush_mode: i32,
        pressure: f32,
        tilt: f32,
        is_eraser: bool,
        flow: f32,
        arc_length: f32,
    ) {
        out_slice[offset] = x;
        out_slice[offset + 1] = y;
        out_slice[offset + 2] = radius;
        out_slice[offset + 3] = alpha;
        out_slice[offset + 4] = f32::from_bits(color_rgb as u32);
        out_slice[offset + 5] = hardness;
        out_slice[offset + 6] = f32::from_bits(brush_mode as u32);
        out_slice[offset + 7] = pressure;
        out_slice[offset + 8] = tilt;
        out_slice[offset + 9] = f32::from_bits(if is_eraser { 1u32 } else { 0u32 });
        out_slice[offset + 10] = flow;
        out_slice[offset + 11] = arc_length;
    }

    /// Begins a new stroke and outputs the initial anchor dab into the circular ring buffer.
    pub fn start_stroke_ring(
        &mut self,
        world_x: f32,
        world_y: f32,
        pressure: f32,
        event_time_millis: i64,
        tilt: f32,
        base_slice: &mut [f32],
        head_index: u64,
        capacity: usize,
    ) -> usize {
        self.is_stroke_active = true;
        self.current_stroke_id += 1;
        self.last_x = world_x;
        self.last_y = world_y;
        self.raw_last_x = world_x;
        self.raw_last_y = world_y;
        self.micro_x = world_x;
        self.micro_y = world_y;
        self.last_event_time_millis = event_time_millis;
        self.tan_x = 0.0;
        self.tan_y = 0.0;
        self.has_prev_tangent = false;
        self.last_velocity_norm = 0.0;

        let clamped_p = if pressure <= 0.001 { 0.05 } else { pressure.clamp(0.01, 1.0) };
        let (eff_size, eff_alpha, eff_hardness, eff_flow) = self.evaluate_dynamics(clamped_p, 0.0);
        self.last_raw_p = clamped_p;
        self.raw_last_raw_p = clamped_p;
        self.last_size_p = eff_size;
        self.last_alpha = eff_alpha;
        self.last_hardness = eff_hardness;
        self.last_flow = eff_flow;
        self.distance_from_last_dab = 0.0;
        self.total_arc_length = 0.0;
        self.raw_vel_x = 0.0;
        self.raw_vel_y = 0.0;

        let clamped_tilt = tilt.clamp(0.0, 1.0);
        self.last_tilt = clamped_tilt;
        self.raw_last_tilt = clamped_tilt;
        self.last_tilt_scale = self.compute_tilt_scale(clamped_tilt);

        self.raw_trail.clear();
        self.raw_trail.push(TrailSample {
            x: world_x,
            y: world_y,
            raw_p: clamped_p,
            tilt: clamped_tilt,
            vel_norm: 0.0,
        });
        self.trail_cursor = 0;

        let radius = (self.properties.min_radius).max((self.properties.size * 0.5) * self.last_size_p * self.last_tilt_scale);

        if capacity == 0 {
            return 0;
        }

        let slot = (head_index as usize) % capacity;
        let offset = slot * STRIDE_FLOATS;
        if offset + STRIDE_FLOATS <= base_slice.len() {
            Self::push_dab_to_slice(
                base_slice,
                offset,
                world_x,
                world_y,
                radius,
                self.last_alpha,
                self.properties.color_rgb,
                self.last_hardness,
                self.properties.brush_mode,
                self.last_raw_p,
                clamped_tilt,
                self.properties.is_eraser,
                self.last_flow,
                0.0,
            );
            1
        } else {
            0
        }
    }

    /// Begins a new stroke and outputs the initial anchor dab into a linear slice.
    pub fn start_stroke(
        &mut self,
        world_x: f32,
        world_y: f32,
        pressure: f32,
        event_time_millis: i64,
        tilt: f32,
        out_slice: &mut [f32],
    ) -> usize {
        let cap = out_slice.len() / STRIDE_FLOATS;
        self.start_stroke_ring(world_x, world_y, pressure, event_time_millis, tilt, out_slice, 0, cap)
    }

    /// Adds a continuous stylus motion point with Procreate StreamLine adaptive stabilization,
    /// pressure/velocity dynamics curves, and equidistant sub-pixel dab interpolation.
    pub fn add_point_ring(
        &mut self,
        world_x: f32,
        world_y: f32,
        pressure: f32,
        event_time_millis: i64,
        tilt: f32,
        base_slice: &mut [f32],
        head_index: u64,
        capacity: usize,
    ) -> usize {
        if !self.is_stroke_active {
            return self.start_stroke_ring(world_x, world_y, pressure, event_time_millis, tilt, base_slice, head_index, capacity);
        }
        if capacity == 0 {
            return 0;
        }

        let dt_seconds = if self.last_event_time_millis >= 0 && event_time_millis > self.last_event_time_millis {
            let dt = (event_time_millis - self.last_event_time_millis) as f64 / 1000.0;
            dt.clamp(0.001, 0.1)
        } else if self.last_event_time_millis >= 0 && event_time_millis == self.last_event_time_millis {
            0.004
        } else {
            0.0083
        };

        // Screen-space velocity normalized against ~2500 px/s, smoothed with rate-invariant EMA
        let zoom = if self.viewport_zoom > 0.001 { self.viewport_zoom as f64 } else { 1.0 };
        let raw_dist_world = (world_x - self.raw_last_x).hypot(world_y - self.raw_last_y) as f64;
        let screen_dist = raw_dist_world * zoom;
        let inst_speed = screen_dist / dt_seconds.max(0.001);
        let inst_v_norm = (inst_speed / 2500.0).clamp(0.0, 1.0) as f32;
        let tau_v = if self.properties.stabilizer > 0.001 {
            0.035_f64.max((self.properties.stabilizer as f64) * 0.08)
        } else {
            0.035
        };
        let v_weight = (1.0 - (-dt_seconds / tau_v).exp()).clamp(0.01, 1.0) as f32;
        let current_v_norm = self.last_velocity_norm + (inst_v_norm - self.last_velocity_norm) * v_weight;
        self.last_velocity_norm = current_v_norm;

        if event_time_millis >= 0 {
            self.last_event_time_millis = event_time_millis;
        }

        let (target_x, target_y, target_raw_p, target_tilt) = if self.properties.stabilizer > 0.001 {
            let stab = self.properties.stabilizer.clamp(0.001, 1.0);
            let tau = (stab as f64).powf(1.25) * 0.18;

            let weight = (1.0 - (-dt_seconds / tau).exp()).clamp(0.005, 1.0) as f32;

            // Velocity feed-forward for curvature preservation (prevents 1st-order arc collapse)
            let pred_x = if self.has_prev_tangent {
                self.last_x + self.tan_x * (0.20 * weight)
            } else {
                self.last_x
            };
            let pred_y = if self.has_prev_tangent {
                self.last_y + self.tan_y * (0.20 * weight)
            } else {
                self.last_y
            };

            let tx = pred_x + (world_x - pred_x) * weight;
            let ty = pred_y + (world_y - pred_y) * weight;

            // StreamLine smooths pressure and tilt along with position
            let clamped_p = if pressure <= 0.001 { self.last_raw_p } else { pressure.clamp(0.01, 1.0) };
            let p_weight = weight.powf(0.7).clamp(0.1, 1.0);
            let tp = self.last_raw_p + (clamped_p - self.last_raw_p) * p_weight;
            let clamped_tilt = tilt.clamp(0.0, 1.0);
            let tt = self.last_tilt + (clamped_tilt - self.last_tilt) * p_weight;

            (tx, ty, tp, tt)
        } else {
            let clamped_p = if pressure <= 0.001 { self.last_raw_p } else { pressure.clamp(0.01, 1.0) };
            (world_x, world_y, clamped_p, tilt.clamp(0.0, 1.0))
        };

        let inst_vx = (world_x - self.raw_last_x) / (dt_seconds as f32).max(0.001);
        let inst_vy = (world_y - self.raw_last_y) / (dt_seconds as f32).max(0.001);
        let rv_w = (1.0 - (-dt_seconds / 0.025).exp()).clamp(0.15, 1.0) as f32;
        self.raw_vel_x = self.raw_vel_x + (inst_vx - self.raw_vel_x) * rv_w;
        self.raw_vel_y = self.raw_vel_y + (inst_vy - self.raw_vel_y) * rv_w;

        let raw_sample_p = if pressure <= 0.001 { self.raw_last_raw_p } else { pressure.clamp(0.01, 1.0) };
        let raw_sample_tilt = tilt.clamp(0.0, 1.0);
        self.raw_last_raw_p = raw_sample_p;
        self.raw_last_tilt = raw_sample_tilt;

        // Micro-denoised trajectory sample for faithful curved liftoff
        if self.properties.stabilizer > 0.001 {
            let stab = self.properties.stabilizer.clamp(0.001, 1.0);
            let tau_micro = (stab as f64) * 0.009;
            let micro_w = if tau_micro > 1e-4 {
                (1.0 - (-dt_seconds / tau_micro).exp()).clamp(0.35, 1.0) as f32
            } else {
                1.0
            };
            self.micro_x += (world_x - self.micro_x) * micro_w;
            self.micro_y += (world_y - self.micro_y) * micro_w;

            let min_sample_step = (1.5 / zoom as f32).clamp(0.8, 3.0);
            let should_push = match self.raw_trail.last() {
                Some(prev) => (self.micro_x - prev.x).hypot(self.micro_y - prev.y) >= min_sample_step,
                None => true,
            };
            if should_push {
                self.raw_trail.push(TrailSample {
                    x: self.micro_x,
                    y: self.micro_y,
                    raw_p: raw_sample_p,
                    tilt: raw_sample_tilt,
                    vel_norm: current_v_norm,
                });
                if self.raw_trail.len() > 256 {
                    let drop = self.raw_trail.len() - 192;
                    self.raw_trail.drain(0..drop);
                    self.trail_cursor = self.trail_cursor.saturating_sub(drop);
                }
            }
        } else {
            self.micro_x = world_x;
            self.micro_y = world_y;
        }

        self.raw_last_x = world_x;
        self.raw_last_y = world_y;

        let raw_p = target_raw_p;
        let prev_state = TipState {
            size_p: self.last_size_p,
            alpha: self.last_alpha,
            hardness: self.last_hardness,
            flow: self.last_flow,
            raw_p: self.last_raw_p,
            tilt: self.last_tilt,
            tilt_scale: self.last_tilt_scale,
        };

        let (current_size_p, current_alpha, current_hardness, current_flow) =
            self.evaluate_dynamics(raw_p, current_v_norm);

        let clamped_tilt = target_tilt;
        let current_tilt_scale = self.compute_tilt_scale(clamped_tilt);

        self.last_raw_p = raw_p;
        self.last_size_p = current_size_p;
        self.last_alpha = current_alpha;
        self.last_hardness = current_hardness;
        self.last_flow = current_flow;
        self.last_tilt = clamped_tilt;
        self.last_tilt_scale = current_tilt_scale;

        let p1_x = self.last_x;
        let p1_y = self.last_y;
        let p2_x = target_x;
        let p2_y = target_y;
        let dx = p2_x - p1_x;
        let dy = p2_y - p1_y;
        let chord_dist = dx.hypot(dy);

        if chord_dist < 0.001 {
            return 0;
        }

        let end_state = TipState {
            size_p: current_size_p,
            alpha: current_alpha,
            hardness: current_hardness,
            flow: current_flow,
            raw_p,
            tilt: clamped_tilt,
            tilt_scale: current_tilt_scale,
        };

        let is_cubic = self.properties.stabilizer > 0.001;
        let (t1_x, t1_y, t2_x, t2_y) = if is_cubic {
            let (mut t1_x, mut t1_y) = if self.has_prev_tangent {
                (self.tan_x, self.tan_y)
            } else {
                (dx, dy)
            };
            let (mut t2_x, mut t2_y) = (dx, dy);

            let max_tan = 1.25 * chord_dist;
            let t1_len = t1_x.hypot(t1_y);
            if t1_len > max_tan && t1_len > 1e-4 {
                let s = max_tan / t1_len;
                t1_x *= s;
                t1_y *= s;
            }
            let t2_len = t2_x.hypot(t2_y);
            if t2_len > max_tan && t2_len > 1e-4 {
                let s = max_tan / t2_len;
                t2_x *= s;
                t2_y *= s;
            }

            self.tan_x = t2_x;
            self.tan_y = t2_y;
            self.has_prev_tangent = true;
            (t1_x, t1_y, t2_x, t2_y)
        } else {
            self.has_prev_tangent = false;
            (dx, dy, dx, dy)
        };

        let dabs_written = self.emit_hermite_segment(
            p1_x,
            p1_y,
            p2_x,
            p2_y,
            t1_x,
            t1_y,
            t2_x,
            t2_y,
            is_cubic,
            &prev_state,
            &end_state,
            base_slice,
            head_index,
            capacity,
        );

        self.last_x = target_x;
        self.last_y = target_y;

        if self.properties.stabilizer > 0.001 {
            // Advance chronological cursor along raw_trail to stay aligned with stabilized tail
            while self.trail_cursor + 1 < self.raw_trail.len() {
                let a = self.raw_trail[self.trail_cursor];
                let b = self.raw_trail[self.trail_cursor + 1];
                let vx = b.x - a.x;
                let vy = b.y - a.y;
                let len_sq = vx * vx + vy * vy;
                if len_sq < 1e-6 {
                    self.trail_cursor += 1;
                    continue;
                }
                let proj = ((self.last_x - a.x) * vx + (self.last_y - a.y) * vy) / len_sq;
                if proj >= 0.5 {
                    self.trail_cursor += 1;
                } else {
                    break;
                }
            }
        }

        dabs_written
    }

    fn emit_hermite_segment(
        &mut self,
        p1_x: f32,
        p1_y: f32,
        p2_x: f32,
        p2_y: f32,
        t1_x: f32,
        t1_y: f32,
        t2_x: f32,
        t2_y: f32,
        is_cubic: bool,
        start_state: &TipState,
        end_state: &TipState,
        base_slice: &mut [f32],
        head_index: u64,
        capacity: usize,
    ) -> usize {
        let dx = p2_x - p1_x;
        let dy = p2_y - p1_y;
        let chord_dist = dx.hypot(dy);
        if chord_dist < 0.001 || capacity == 0 {
            return 0;
        }

        let (a_x, a_y, b_x, b_y, c_x, c_y, d_x, d_y, seg_dist) = if is_cubic {
            let ax = 2.0 * p1_x - 2.0 * p2_x + t1_x + t2_x;
            let ay = 2.0 * p1_y - 2.0 * p2_y + t1_y + t2_y;
            let bx = -3.0 * p1_x + 3.0 * p2_x - 2.0 * t1_x - t2_x;
            let by = -3.0 * p1_y + 3.0 * p2_y - 2.0 * t1_y - t2_y;
            let cx = t1_x;
            let cy = t1_y;

            let q1_x = ((ax * 0.25 + bx) * 0.25 + cx) * 0.25 + p1_x;
            let q1_y = ((ay * 0.25 + by) * 0.25 + cy) * 0.25 + p1_y;
            let mid_x = ((ax * 0.5 + bx) * 0.5 + cx) * 0.5 + p1_x;
            let mid_y = ((ay * 0.5 + by) * 0.5 + cy) * 0.5 + p1_y;
            let q3_x = ((ax * 0.75 + bx) * 0.75 + cx) * 0.75 + p1_x;
            let q3_y = ((ay * 0.75 + by) * 0.75 + cy) * 0.75 + p1_y;
            let arc_len = (q1_x - p1_x).hypot(q1_y - p1_y)
                + (mid_x - q1_x).hypot(mid_y - q1_y)
                + (q3_x - mid_x).hypot(q3_y - mid_y)
                + (p2_x - q3_x).hypot(p2_y - q3_y);

            (ax, ay, bx, by, cx, cy, p1_x, p1_y, chord_dist.max(arc_len))
        } else {
            (0.0, 0.0, 0.0, 0.0, dx, dy, p1_x, p1_y, chord_dist)
        };

        let avg_size_p = (start_state.size_p + end_state.size_p) * 0.5;
        let avg_tilt_scale = (start_state.tilt_scale + end_state.tilt_scale) * 0.5;
        let radius = (self.properties.min_radius).max((self.properties.size * 0.5) * avg_size_p * avg_tilt_scale);
        let step_size = 0.8_f32.max(radius * self.properties.spacing * 2.0);

        let mut d = step_size - self.distance_from_last_dab;
        let mut last_placed_d = -1.0_f32;
        let mut dabs_written = 0;
        let arc_base = self.total_arc_length;

        while d <= seg_dist && dabs_written < capacity {
            let dab_arc = arc_base + d;
            let u = (d / seg_dist).clamp(0.0, 1.0);
            let ix = ((a_x * u + b_x) * u + c_x) * u + d_x;
            let iy = ((a_y * u + b_y) * u + c_y) * u + d_y;
            let ip_size = start_state.size_p + (end_state.size_p - start_state.size_p) * u;
            let dab_alpha = start_state.alpha + (end_state.alpha - start_state.alpha) * u;
            let ip_hardness = start_state.hardness + (end_state.hardness - start_state.hardness) * u;
            let ip_flow = start_state.flow + (end_state.flow - start_state.flow) * u;
            let ip_raw_p = start_state.raw_p + (end_state.raw_p - start_state.raw_p) * u;
            let ip_tilt = start_state.tilt + (end_state.tilt - start_state.tilt) * u;
            let ip_tilt_scale = start_state.tilt_scale + (end_state.tilt_scale - start_state.tilt_scale) * u;
            let ir = (self.properties.min_radius).max((self.properties.size * 0.5) * ip_size * ip_tilt_scale);

            if self.properties.brush_mode == 2 && ir >= 3.0 && seg_dist > 0.001 {
                let tan_eval_x = (3.0 * a_x * u + 2.0 * b_x) * u + c_x;
                let tan_eval_y = (3.0 * a_y * u + 2.0 * b_y) * u + c_y;
                let tan_len = tan_eval_x.hypot(tan_eval_y);
                let (norm_x, norm_y) = if tan_len > 0.001 {
                    (-tan_eval_y / tan_len, tan_eval_x / tan_len)
                } else {
                    (0.0, 1.0)
                };

                let bristle_spread = ir * 0.45;
                let filament_r = ir * 0.65;
                let fil_alpha = dab_alpha * 0.75;

                // Center core dab
                let slot0 = (head_index as usize + dabs_written) % capacity;
                let off0 = slot0 * STRIDE_FLOATS;
                if off0 + STRIDE_FLOATS <= base_slice.len() {
                    Self::push_dab_to_slice(
                        base_slice,
                        off0,
                        ix,
                        iy,
                        ir * 0.85,
                        dab_alpha * 0.85,
                        self.properties.color_rgb,
                        ip_hardness,
                        self.properties.brush_mode,
                        ip_raw_p,
                        ip_tilt,
                        self.properties.is_eraser,
                        ip_flow,
                        dab_arc,
                    );
                    dabs_written += 1;
                }

                // Left bristle filament
                if dabs_written < capacity {
                    let slot1 = (head_index as usize + dabs_written) % capacity;
                    let off1 = slot1 * STRIDE_FLOATS;
                    if off1 + STRIDE_FLOATS <= base_slice.len() {
                        Self::push_dab_to_slice(
                            base_slice,
                            off1,
                            ix + norm_x * bristle_spread,
                            iy + norm_y * bristle_spread,
                            filament_r,
                            fil_alpha,
                            self.properties.color_rgb,
                            ip_hardness,
                            self.properties.brush_mode,
                            ip_raw_p,
                            ip_tilt,
                            self.properties.is_eraser,
                            ip_flow,
                            dab_arc,
                        );
                        dabs_written += 1;
                    }
                }

                // Right bristle filament
                if dabs_written < capacity {
                    let slot2 = (head_index as usize + dabs_written) % capacity;
                    let off2 = slot2 * STRIDE_FLOATS;
                    if off2 + STRIDE_FLOATS <= base_slice.len() {
                        Self::push_dab_to_slice(
                            base_slice,
                            off2,
                            ix - norm_x * bristle_spread,
                            iy - norm_y * bristle_spread,
                            filament_r,
                            fil_alpha,
                            self.properties.color_rgb,
                            ip_hardness,
                            self.properties.brush_mode,
                            ip_raw_p,
                            ip_tilt,
                            self.properties.is_eraser,
                            ip_flow,
                            dab_arc,
                        );
                        dabs_written += 1;
                    }
                }

                last_placed_d = d;
            } else {
                let slot = (head_index as usize + dabs_written) % capacity;
                let offset = slot * STRIDE_FLOATS;
                if offset + STRIDE_FLOATS <= base_slice.len() {
                    Self::push_dab_to_slice(
                        base_slice,
                        offset,
                        ix,
                        iy,
                        ir,
                        dab_alpha,
                        self.properties.color_rgb,
                        ip_hardness,
                        self.properties.brush_mode,
                        ip_raw_p,
                        ip_tilt,
                        self.properties.is_eraser,
                        ip_flow,
                        dab_arc,
                    );
                    dabs_written += 1;
                    last_placed_d = d;
                } else {
                    break;
                }
            }
            d += step_size;
        }

        if last_placed_d >= 0.0 {
            self.distance_from_last_dab = seg_dist - last_placed_d;
        } else {
            self.distance_from_last_dab += seg_dist;
        }
        self.total_arc_length = arc_base + seg_dist;

        dabs_written
    }

    /// Adds a continuous stylus motion point with rate-invariant stabilization
    /// and equidistant sub-pixel dab interpolation into a linear slice.
    pub fn add_point(
        &mut self,
        world_x: f32,
        world_y: f32,
        pressure: f32,
        event_time_millis: i64,
        tilt: f32,
        out_slice: &mut [f32],
    ) -> usize {
        let cap = out_slice.len() / STRIDE_FLOATS;
        self.add_point_ring(world_x, world_y, pressure, event_time_millis, tilt, out_slice, 0, cap)
    }

    /// Flushes lazy brush trailing distance when stylus lifts into the circular ring buffer.
    pub fn end_stroke_ring(
        &mut self,
        base_slice: &mut [f32],
        head_index: u64,
        capacity: usize,
    ) -> usize {
        if !self.is_stroke_active {
            return 0;
        }
        self.is_stroke_active = false;
        if capacity == 0 {
            return 0;
        }

        let mut dabs_written = 0;
        if self.properties.stabilizer > 0.001 {
            let direct_chord = (self.raw_last_x - self.last_x).hypot(self.raw_last_y - self.last_y);
            if direct_chord >= 0.8 || self.trail_cursor + 1 < self.raw_trail.len() {
                // Build curved waypoint path from stabilized tail through recorded micro-trajectory
                let mut waypoints: Vec<TrailSample> = Vec::with_capacity(16);
                let start_tip = TrailSample {
                    x: self.last_x,
                    y: self.last_y,
                    raw_p: self.last_raw_p,
                    tilt: self.last_tilt,
                    vel_norm: self.last_velocity_norm,
                };
                waypoints.push(start_tip);

                let start_idx = (self.trail_cursor + 1).min(self.raw_trail.len());
                let mut remaining_arc = 0.0f32;
                let mut prev_x = self.last_x;
                let mut prev_y = self.last_y;
                for s in &self.raw_trail[start_idx..] {
                    remaining_arc += (s.x - prev_x).hypot(s.y - prev_y);
                    prev_x = s.x;
                    prev_y = s.y;
                }
                remaining_arc += (self.raw_last_x - prev_x).hypot(self.raw_last_y - prev_y);

                let min_wp_step = (remaining_arc / 8.0).clamp(4.0, 20.0);
                let mut last_kept_x = self.last_x;
                let mut last_kept_y = self.last_y;

                // Skip early trail samples that are almost behind the stabilized tip direction
                let final_dir_x = self.raw_last_x - self.last_x;
                let final_dir_y = self.raw_last_y - self.last_y;
                for s in &self.raw_trail[start_idx..] {
                    let dist_from_kept = (s.x - last_kept_x).hypot(s.y - last_kept_y);
                    let dist_to_end = (self.raw_last_x - s.x).hypot(self.raw_last_y - s.y);
                    if dist_from_kept >= min_wp_step && dist_to_end >= min_wp_step * 0.5 {
                        // Guard against tiny initial backward step relative to cursor advance
                        if waypoints.len() == 1 && direct_chord > 1.0 {
                            let sx = s.x - self.last_x;
                            let sy = s.y - self.last_y;
                            if self.has_prev_tangent {
                                if sx * self.tan_x + sy * self.tan_y < 0.0 && sx * final_dir_x + sy * final_dir_y < 0.0 {
                                    continue;
                                }
                            }
                        }
                        waypoints.push(*s);
                        last_kept_x = s.x;
                        last_kept_y = s.y;
                    }
                }

                let tail_gap = (self.raw_last_x - last_kept_x).hypot(self.raw_last_y - last_kept_y);
                if tail_gap >= 0.8 {
                    waypoints.push(TrailSample {
                        x: self.raw_last_x,
                        y: self.raw_last_y,
                        raw_p: self.raw_last_raw_p,
                        tilt: self.raw_last_tilt,
                        vel_norm: self.last_velocity_norm,
                    });
                } else if waypoints.len() >= 2 {
                    if let Some(last) = waypoints.last_mut() {
                        last.x = self.raw_last_x;
                        last.y = self.raw_last_y;
                        last.raw_p = self.raw_last_raw_p;
                        last.tilt = self.raw_last_tilt;
                    }
                }

                // Light Laplacian smoothing on interior waypoints to strip residual raw tremor
                if waypoints.len() >= 3 {
                    let orig = waypoints.clone();
                    for i in 1..(waypoints.len() - 1) {
                        waypoints[i].x = 0.2 * orig[i - 1].x + 0.6 * orig[i].x + 0.2 * orig[i + 1].x;
                        waypoints[i].y = 0.2 * orig[i - 1].y + 0.6 * orig[i].y + 0.2 * orig[i + 1].y;
                    }
                }

                if waypoints.len() >= 2 {
                    let mut unit_tangents: Vec<(f32, f32)> = Vec::with_capacity(waypoints.len());
                    let m = waypoints.len() - 1;

                    for i in 0..=m {
                        if i == 0 {
                            let seg_dx = waypoints[1].x - waypoints[0].x;
                            let seg_dy = waypoints[1].y - waypoints[0].y;
                            let seg_l = seg_dx.hypot(seg_dy).max(1e-4);
                            let tan_l = self.tan_x.hypot(self.tan_y);
                            if self.has_prev_tangent && tan_l > 1e-4 {
                                let (mut ux, mut uy) = (self.tan_x / tan_l, self.tan_y / tan_l);
                                let (sx, sy) = (seg_dx / seg_l, seg_dy / seg_l);
                                // Prevent backwards S-loop if stylus reversed > 90 degrees
                                if ux * sx + uy * sy < 0.0 {
                                    ux = ux * 0.25 + sx * 0.75;
                                    uy = uy * 0.25 + sy * 0.75;
                                    let nl = ux.hypot(uy).max(1e-4);
                                    ux /= nl;
                                    uy /= nl;
                                }
                                unit_tangents.push((ux, uy));
                            } else {
                                unit_tangents.push((seg_dx / seg_l, seg_dy / seg_l));
                            }
                        } else if i == m {
                            let seg_dx = waypoints[m].x - waypoints[m - 1].x;
                            let seg_dy = waypoints[m].y - waypoints[m - 1].y;
                            let seg_l = seg_dx.hypot(seg_dy).max(1e-4);
                            let (sx, sy) = (seg_dx / seg_l, seg_dy / seg_l);
                            let rv_len = self.raw_vel_x.hypot(self.raw_vel_y);
                            if rv_len > 25.0 {
                                let (vx, vy) = (self.raw_vel_x / rv_len, self.raw_vel_y / rv_len);
                                if vx * sx + vy * sy > 0.0 {
                                    let bx = sx * 0.65 + vx * 0.35;
                                    let by = sy * 0.65 + vy * 0.35;
                                    let bl = bx.hypot(by).max(1e-4);
                                    unit_tangents.push((bx / bl, by / bl));
                                } else {
                                    unit_tangents.push((sx, sy));
                                }
                            } else {
                                unit_tangents.push((sx, sy));
                            }
                        } else {
                            let d1x = waypoints[i].x - waypoints[i - 1].x;
                            let d1y = waypoints[i].y - waypoints[i - 1].y;
                            let l1 = d1x.hypot(d1y).max(1e-4);
                            let d2x = waypoints[i + 1].x - waypoints[i].x;
                            let d2y = waypoints[i + 1].y - waypoints[i].y;
                            let l2 = d2x.hypot(d2y).max(1e-4);
                            let bx = d1x / l1 + d2x / l2;
                            let by = d1y / l1 + d2y / l2;
                            let bl = bx.hypot(by);
                            if bl > 1e-4 {
                                unit_tangents.push((bx / bl, by / bl));
                            } else {
                                unit_tangents.push((d2x / l2, d2y / l2));
                            }
                        }
                    }

                    let mut cur_state = TipState {
                        size_p: self.last_size_p,
                        alpha: self.last_alpha,
                        hardness: self.last_hardness,
                        flow: self.last_flow,
                        raw_p: self.last_raw_p,
                        tilt: self.last_tilt,
                        tilt_scale: self.last_tilt_scale,
                    };

                    for i in 0..m {
                        if dabs_written >= capacity {
                            break;
                        }
                        let a = waypoints[i];
                        let b = waypoints[i + 1];
                        let seg_chord = (b.x - a.x).hypot(b.y - a.y);
                        if seg_chord < 0.25 {
                            continue;
                        }

                        // Scale unit entry/exit tangents proportionally to each chord length
                        let scale = 0.85 * seg_chord;
                        let (t1_x, t1_y) = (unit_tangents[i].0 * scale, unit_tangents[i].1 * scale);
                        let (t2_x, t2_y) = (unit_tangents[i + 1].0 * scale, unit_tangents[i + 1].1 * scale);

                        let (next_size_p, next_alpha, next_hardness, next_flow) =
                            self.evaluate_dynamics(b.raw_p, b.vel_norm);
                        let next_state = TipState {
                            size_p: next_size_p,
                            alpha: next_alpha,
                            hardness: next_hardness,
                            flow: next_flow,
                            raw_p: b.raw_p,
                            tilt: b.tilt,
                            tilt_scale: self.compute_tilt_scale(b.tilt),
                        };

                        let emitted = self.emit_hermite_segment(
                            a.x,
                            a.y,
                            b.x,
                            b.y,
                            t1_x,
                            t1_y,
                            t2_x,
                            t2_y,
                            true,
                            &cur_state,
                            &next_state,
                            base_slice,
                            head_index + dabs_written as u64,
                            capacity - dabs_written,
                        );
                        dabs_written += emitted;
                        cur_state = next_state;
                    }
                }
            }
        }

        self.distance_from_last_dab = 0.0;
        self.total_arc_length = 0.0;
        self.raw_vel_x = 0.0;
        self.raw_vel_y = 0.0;
        self.last_event_time_millis = 0;
        self.has_prev_tangent = false;
        self.last_velocity_norm = 0.0;
        self.raw_trail.clear();
        self.trail_cursor = 0;
        dabs_written
    }

    /// Snapshots current smoothed tail, raw nib position, tangent, velocity, and tip properties
    /// for real-time stroke prediction. Returns `false` if no stroke is currently active.
    pub fn fill_prediction_state(&self, out: &mut [f32; 12]) -> bool {
        if !self.is_stroke_active {
            return false;
        }
        out[0] = self.last_x;
        out[1] = self.last_y;
        out[2] = self.raw_last_x;
        out[3] = self.raw_last_y;
        out[4] = if self.has_prev_tangent { self.tan_x } else { self.raw_last_x - self.last_x };
        out[5] = if self.has_prev_tangent { self.tan_y } else { self.raw_last_y - self.last_y };
        out[6] = self.raw_vel_x;
        out[7] = self.raw_vel_y;
        out[8] = (self.properties.min_radius).max((self.properties.size * 0.5) * self.last_size_p * self.last_tilt_scale);
        out[9] = self.last_alpha;
        out[10] = self.last_hardness;
        out[11] = self.last_flow;
        true
    }

    /// Flushes lazy brush trailing distance when stylus lifts into a linear slice.
    pub fn end_stroke(&mut self, out_slice: &mut [f32]) -> usize {
        let cap = out_slice.len() / STRIDE_FLOATS;
        self.end_stroke_ring(out_slice, 0, cap)
    }
}

impl BrushProperties {
    #[inline]
    pub fn brush_mode_is_tilt(&self) -> bool {
        self.brush_mode == 1
    }
}

/// Groups ring buffer dabs in range [start_head, start_head + count) into spatial tile buckets.
/// Writes bucket headers [tx, ty, eraser_count, brush_count, eraser_start_index, brush_start_index]
/// into `out_headers` and corresponding dab slot indices into `out_indices`.
/// Returns the number of unique tile buckets generated.
pub fn bin_ring_dabs_to_tiles(
    ring_buf: &[f32],
    capacity: usize,
    start_head: u64,
    count: usize,
    tile_size: f32,
    out_headers: &mut [i32],
    out_indices: &mut [i32],
) -> usize {
    if count == 0 || capacity == 0 || tile_size <= 0.0 {
        return 0;
    }
    let is_pow2 = (capacity & (capacity - 1)) == 0;
    let mask = (capacity - 1) as u64;

    let mut buckets: HashMap<u64, (i32, i32, Vec<i32>, Vec<i32>)> = HashMap::new();

    for i in 0..count {
        let seq = start_head + i as u64;
        let slot = if is_pow2 {
            (seq & mask) as usize
        } else {
            (seq % capacity as u64) as usize
        };

        let offset = slot * STRIDE_FLOATS;
        if offset + STRIDE_FLOATS > ring_buf.len() {
            continue;
        }

        let x = ring_buf[offset + 0];
        let y = ring_buf[offset + 1];
        let radius = ring_buf[offset + 2];
        let is_eraser = ring_buf[offset + 9].to_bits() != 0;

        let reach = radius + 2.0;
        let min_tx = ((x - reach) / tile_size).floor() as i32;
        let max_tx = ((x + reach) / tile_size).floor() as i32;
        let min_ty = ((y - reach) / tile_size).floor() as i32;
        let max_ty = ((y + reach) / tile_size).floor() as i32;

        for ty in min_ty..=max_ty {
            for tx in min_tx..=max_tx {
                let key = ((tx as u32 as u64) << 32) | (ty as u32 as u64);
                let entry = buckets.entry(key).or_insert_with(|| (tx, ty, Vec::new(), Vec::new()));
                if is_eraser {
                    entry.2.push(slot as i32);
                } else {
                    entry.3.push(slot as i32);
                }
            }
        }
    }

    let max_buckets = out_headers.len() / 6;
    let mut bucket_idx = 0;
    let mut current_index_pos = 0;

    for (_, (tx, ty, erasers, brushes)) in buckets {
        if bucket_idx >= max_buckets {
            break;
        }
        if current_index_pos + erasers.len() + brushes.len() > out_indices.len() {
            break;
        }

        let eraser_start = current_index_pos;
        let eraser_count = erasers.len();
        out_indices[eraser_start..eraser_start + eraser_count].copy_from_slice(&erasers);
        current_index_pos += eraser_count;

        let brush_start = current_index_pos;
        let brush_count = brushes.len();
        out_indices[brush_start..brush_start + brush_count].copy_from_slice(&brushes);
        current_index_pos += brush_count;

        let h_offset = bucket_idx * 6;
        out_headers[h_offset + 0] = tx;
        out_headers[h_offset + 1] = ty;
        out_headers[h_offset + 2] = eraser_count as i32;
        out_headers[h_offset + 3] = brush_count as i32;
        out_headers[h_offset + 4] = eraser_start as i32;
        out_headers[h_offset + 5] = brush_start as i32;

        bucket_idx += 1;
    }

    bucket_idx
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_bezier_curve_identity() {
        let curve = BezierCurve::new(0.0, 0.0, 1.0, 1.0, 0.0, 1.0);
        let mid = curve.solve_y(0.5);
        assert!((mid - 0.5).abs() < 1e-3);
    }

    #[test]
    fn test_bezier_curve_min_max_scaling() {
        let curve = BezierCurve::new(0.0, 0.0, 1.0, 1.0, 0.2, 0.8);
        assert!((curve.solve_y(0.0) - 0.2).abs() < 1e-4);
        assert!((curve.solve_y(1.0) - 0.8).abs() < 1e-4);
    }

    #[test]
    fn test_brush_engine_start_stroke() {
        let mut engine = BrushEngine::new(BrushProperties::default());
        let mut out = [0.0f32; STRIDE_FLOATS * 10];
        let count = engine.start_stroke(100.0, 200.0, 0.5, 1000, 0.0, &mut out);
        assert_eq!(count, 1);
        assert_eq!(out[0], 100.0);
        assert_eq!(out[1], 200.0);
        assert!(out[2] > 0.0); // radius
        assert!(out[3] > 0.0); // alpha
    }

    #[test]
    fn test_brush_engine_spacing_interpolation() {
        let mut props = BrushProperties::default();
        props.size = 20.0;
        props.spacing = 0.5;
        let mut engine = BrushEngine::new(props);

        let mut out = [0.0f32; STRIDE_FLOATS * 100];
        let c1 = engine.start_stroke(0.0, 0.0, 0.5, 1000, 0.0, &mut out);
        assert_eq!(c1, 1);

        // Move 50 pixels along X
        let c2 = engine.add_point(50.0, 0.0, 0.5, 1016, 0.0, &mut out);
        assert_eq!(c2, 12, "Expected exactly 12 dabs along 50px segment, got {}", c2);
        // Cumulative arc length in slot 11 increases monotonically from first dab to last dab
        assert!(out[11] > 0.0);
        assert!(out[(c2 - 1) * STRIDE_FLOATS + 11] > out[11]);

        // Prediction state reports active smoothed & raw coordinates and positive velocity
        let mut pred = [0.0f32; 12];
        assert!(engine.fill_prediction_state(&mut pred));
        assert!(pred[2] >= pred[0]); // raw_x >= smoothed_x
        assert!(pred[6] > 0.0);      // positive vx along +X
        assert!(pred[8] > 0.0);      // positive radius
    }

    #[test]
    fn test_brush_engine_ring_buffer_wrap() {
        let mut props = BrushProperties::default();
        props.size = 20.0;
        props.spacing = 0.5;
        let mut engine = BrushEngine::new(props);

        // Ring buffer with small capacity of 8 slots
        const CAP: usize = 8;
        let mut ring = [0.0f32; STRIDE_FLOATS * CAP];

        // Start stroke at head 6 (slot 6)
        let c1 = engine.start_stroke_ring(0.0, 0.0, 0.5, 1000, 0.0, &mut ring, 6, CAP);
        assert_eq!(c1, 1);
        assert_eq!(ring[6 * STRIDE_FLOATS], 0.0); // placed at slot 6

        // Add point with head 7 (should place dabs wrapping from slot 7 to 0, 1, 2...)
        let c2 = engine.add_point_ring(50.0, 0.0, 0.5, 1016, 0.0, &mut ring, 7, CAP);
        assert!(c2 > 0);
        // Dab at slot 7 (head 7)
        assert!(ring[7 * STRIDE_FLOATS] > 0.0);
        // Dab wrapped to slot 0 (head 8 % 8 = 0)
        assert!(ring[0 * STRIDE_FLOATS] > 0.0);
    }

    #[test]
    fn test_brush_engine_integer_bit_encoding() {
        let mut props = BrushProperties::default();
        props.brush_mode = 1; // Pencil
        props.is_eraser = true; // Eraser
        props.color_rgb = 0x123456;
        let mut engine = BrushEngine::new(props);

        let mut out = [0.0f32; STRIDE_FLOATS * 10];
        let count = engine.start_stroke(10.0, 20.0, 0.5, 1000, 0.0, &mut out);
        assert_eq!(count, 1);

        // Offset 4: color_rgb as u32 bits
        assert_eq!(out[4].to_bits(), 0x123456);
        // Offset 6: brush_mode as u32 bits
        assert_eq!(out[6].to_bits(), 1);
        // Offset 9: is_eraser as u32 bits
        assert_eq!(out[9].to_bits(), 1);
    }

    #[test]
    fn test_bin_ring_dabs_to_tiles() {
        let mut ring = [0.0f32; STRIDE_FLOATS * 10];
        // Slot 0: dab at (10, 10), radius 5 (inside tile 0,0)
        ring[0] = 10.0;
        ring[1] = 10.0;
        ring[2] = 5.0;
        ring[9] = f32::from_bits(0); // brush

        // Slot 1: dab at (600, 10), radius 5 (inside tile 1,0)
        ring[STRIDE_FLOATS + 0] = 600.0;
        ring[STRIDE_FLOATS + 1] = 10.0;
        ring[STRIDE_FLOATS + 2] = 5.0;
        ring[STRIDE_FLOATS + 9] = f32::from_bits(1); // eraser

        let mut headers = [0i32; 60];
        let mut indices = [0i32; 60];
        let count = bin_ring_dabs_to_tiles(&ring, 10, 0, 2, 512.0, &mut headers, &mut indices);
        assert_eq!(count, 2);
    }
    #[test]
    fn test_paintbrush_bristle_filament_generation() {
        let mut props = BrushProperties::default();
        props.brush_mode = 2; // Paintbrush
        props.size = 20.0;
        props.spacing = 0.5;
        let mut engine = BrushEngine::new(props);

        let mut out = [0.0f32; STRIDE_FLOATS * 100];
        let c1 = engine.start_stroke(0.0, 0.0, 0.5, 1000, 0.0, &mut out);
        assert_eq!(c1, 1);

        let c2 = engine.add_point(50.0, 0.0, 0.5, 1016, 0.0, &mut out);
        assert_eq!(c2, 12 * 3, "Expected 3 filaments per dab step for paintbrush");
    }

    #[test]
    fn test_streamline_smoothing_and_cubic_spline() {
        let mut props = BrushProperties::default();
        props.size = 20.0;
        props.spacing = 0.1;
        props.stabilizer = 0.5; // 50% StreamLine
        let mut engine = BrushEngine::new(props);

        let mut out = [0.0f32; STRIDE_FLOATS * 500];
        let c1 = engine.start_stroke(0.0, 0.0, 1.0, 1000, 0.0, &mut out);
        assert_eq!(c1, 1);

        // Abrupt jump to (100, 0) over 100ms
        let c2 = engine.add_point(100.0, 0.0, 1.0, 1100, 0.0, &mut out);
        assert!(c2 > 0);
        let last_x = out[(c2 - 1) * STRIDE_FLOATS];
        assert!(last_x < 80.0, "Expected smoothed position < 80.0, got {}", last_x);
        assert!(last_x > 20.0, "Expected forward progress > 20.0, got {}", last_x);

        // End stroke flushes cleanly to endpoint
        let mut end_out = [0.0f32; STRIDE_FLOATS * 500];
        let c3 = engine.end_stroke(&mut end_out);
        assert!(c3 > 0);
        let final_x = end_out[(c3 - 1) * STRIDE_FLOATS];
        assert!(final_x >= 90.0, "Expected final flushed dab >= 90.0, got {}", final_x);
    }

    #[test]
    fn test_streamline_pressure_smoothing() {
        let mut props = BrushProperties::default();
        props.size = 20.0;
        props.spacing = 0.1;
        props.stabilizer = 0.6; // StreamLine active
        let mut engine = BrushEngine::new(props);

        let mut out = [0.0f32; STRIDE_FLOATS * 100];
        // Start stroke with low pressure 0.2
        engine.start_stroke(0.0, 0.0, 0.2, 1000, 0.0, &mut out);

        // Sudden pressure jump to 1.0
        let c = engine.add_point(50.0, 0.0, 1.0, 1016, 0.0, &mut out);
        assert!(c > 0);
        // Under StreamLine, initial dabs along segment should transition smoothly rather than jump to max radius
        let first_r = out[2];
        let last_r = out[(c - 1) * STRIDE_FLOATS + 2];
        assert!(first_r < last_r, "Radius should smoothly ramp up along the spline");
    }

    #[test]
    fn test_velocity_modulates_size_and_opacity() {
        let mut props = BrushProperties::default();
        props.size = 40.0;
        props.opacity = 1.0;
        props.spacing = 0.2;
        props.size_curve = BezierCurve::neutral();
        props.opacity_curve = BezierCurve::neutral();
        // Fast movement tapers size and opacity down to 25%
        props.size_velocity_curve = BezierCurve::new(0.0, 0.0, 1.0, 1.0, 1.0, 0.25);
        props.opacity_velocity_curve = BezierCurve::new(0.0, 0.0, 1.0, 1.0, 1.0, 0.25);

        let mut engine = BrushEngine::new(props);
        let mut out = [0.0f32; STRIDE_FLOATS * 200];
        let c1 = engine.start_stroke(0.0, 0.0, 1.0, 0, 0.0, &mut out);
        assert_eq!(c1, 1);
        let start_r = out[2];
        let start_a = out[3];

        // Rapid movement: 400px over 100ms across 10 steps -> 4000 px/s (saturated high velocity)
        let mut last_r = start_r;
        let mut last_a = start_a;
        for i in 1..=10 {
            let c = engine.add_point(i as f32 * 40.0, 0.0, 1.0, i * 10, 0.0, &mut out);
            if c > 0 {
                last_r = out[(c - 1) * STRIDE_FLOATS + 2];
                last_a = out[(c - 1) * STRIDE_FLOATS + 3];
            }
        }
        assert!(last_r < start_r * 0.6, "Expected fast velocity to shrink radius: start={}, last={}", start_r, last_r);
        assert!(last_a < start_a * 0.6, "Expected fast velocity to reduce opacity: start={}, last={}", start_a, last_a);
    }

    #[test]
    fn test_hardness_and_flow_curves() {
        let mut props = BrushProperties::default();
        props.brush_mode = 1; // Pencil
        props.hardness = 0.80;
        props.flow = 0.50;
        props.hardness_curve = BezierCurve::new(0.0, 0.0, 1.0, 1.0, 0.25, 1.0);
        props.flow_curve = BezierCurve::new(0.0, 0.0, 1.0, 1.0, 0.20, 0.80);

        let mut engine = BrushEngine::new(props);
        let mut out = [0.0f32; STRIDE_FLOATS * 10];

        // Low pressure (0.01)
        let c_low = engine.start_stroke(0.0, 0.0, 0.01, 1000, 0.0, &mut out);
        assert_eq!(c_low, 1);
        assert!((out[5] - 0.20).abs() < 0.03, "Expected low pressure hardness ~0.20, got {}", out[5]);
        assert!((out[10] - 0.10).abs() < 0.03, "Expected low pressure flow ~0.10 (0.5 * 0.20), got {}", out[10]);

        // Full pressure (1.0)
        let c_high = engine.start_stroke(0.0, 0.0, 1.0, 1000, 0.0, &mut out);
        assert_eq!(c_high, 1);
        assert!((out[5] - 0.80).abs() < 0.03, "Expected high pressure hardness ~0.80, got {}", out[5]);
        assert!((out[10] - 0.40).abs() < 0.03, "Expected high pressure flow ~0.40 (0.5 * 0.80), got {}", out[10]);
    }

    #[test]
    fn test_stabilizer_liftoff_follows_curved_trajectory() {
        let mut props = BrushProperties::default();
        props.size = 16.0;
        props.spacing = 0.15;
        props.stabilizer = 0.85; // Strong StreamLine
        let mut engine = BrushEngine::new(props);

        let mut out = [0.0f32; STRIDE_FLOATS * 400];
        let mut t = 1000i64;
        engine.start_stroke(0.0, 0.0, 0.9, t, 0.0, &mut out);

        // Sweep quickly in a smooth 90-degree curve: +X up to (160, 0), then turning smoothly into +Y toward (200, 140)
        let pts = [
            (30.0f32, 0.0f32),
            (60.0, 0.0),
            (95.0, 2.0),
            (130.0, 8.0),
            (158.0, 22.0),
            (178.0, 48.0),
            (190.0, 80.0),
            (196.0, 112.0),
            (200.0, 140.0),
        ];
        for (px, py) in pts {
            t += 8;
            engine.add_point(px, py, 0.8, t, 0.0, &mut out);
        }

        // Capture where stabilized head was right before lift
        let pre_lift_x = engine.last_x;
        let pre_lift_y = engine.last_y;
        assert!(pre_lift_x < 170.0 && pre_lift_y < 90.0, "Should still be trailing behind curve ({}, {})", pre_lift_x, pre_lift_y);

        let mut end_out = [0.0f32; STRIDE_FLOATS * 400];
        let flushed = engine.end_stroke(&mut end_out);
        assert!(flushed >= 8, "Expected multiple flushed dabs, got {}", flushed);

        // Straight chord midpoint from (pre_lift_x, pre_lift_y) -> (200, 140):
        let chord_dx = 200.0 - pre_lift_x;
        let chord_dy = 140.0 - pre_lift_y;
        let chord_len = chord_dx.hypot(chord_dy);
        let nx = -chord_dy / chord_len;
        let ny = chord_dx / chord_len;

        // Check max perpendicular bow outward toward the upper-right bend (+X, -Y side of chord)
        let mut max_bow = 0.0f32;
        for i in 0..flushed {
            let x = end_out[i * STRIDE_FLOATS];
            let y = end_out[i * STRIDE_FLOATS + 1];
            let signed_dist = (x - pre_lift_x) * nx + (y - pre_lift_y) * ny;
            if signed_dist.abs() > max_bow {
                max_bow = signed_dist.abs();
            }
        }
        assert!(max_bow > 12.0, "Expected curved trajectory liftoff (bow > 12px from straight chord), got {}", max_bow);

        let final_x = end_out[(flushed - 1) * STRIDE_FLOATS];
        let final_y = end_out[(flushed - 1) * STRIDE_FLOATS + 1];
        assert!((final_x - 200.0).hypot(final_y - 140.0) < 12.0, "Final dab should approach lift point (200, 140), got ({}, {})", final_x, final_y);
    }
}

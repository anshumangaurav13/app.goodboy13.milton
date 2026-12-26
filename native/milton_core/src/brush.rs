//! High-performance native brush engine and stroke interpolation for Milton.
//!
//! Provides sub-pixel equidistant dab spacing, rate-invariant lazy brush stabilization,
//! and cubic Bezier pressure/opacity response curves with Newton-Raphson solvers.

use std::collections::HashMap;

pub const STRIDE_FLOATS: usize = 16;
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
    pub pooling: f32,
    pub skip: f32,
    pub jitter: f32,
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
            pooling: 0.0,
            skip: 0.0,
            jitter: 0.0,
        }
    }
}

pub struct BrushEngine {
    pub properties: BrushProperties,
    pub viewport_zoom: f32,
    last_x: f32,
    last_y: f32,
    raw_last_x: f32,
    raw_last_y: f32,
    last_event_time_millis: i64,
    last_size_p: f32,
    last_alpha: f32,
    last_hardness: f32,
    last_flow: f32,
    last_raw_p: f32,
    last_velocity_norm: f32,
    last_tip_angle: i32,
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
    prev_dir_x: f32,
    prev_dir_y: f32,
    has_prev_dir: bool,
    ball_wetness: f32,
    edge_accum: f32,
    corner_pool: f32,
    dab_seq: u64,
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
            last_event_time_millis: -1,
            last_size_p: 0.5,
            last_alpha: 1.0,
            last_hardness: 0.85,
            last_flow: 1.0,
            last_raw_p: 0.5,
            last_velocity_norm: 0.0,
            last_tip_angle: 0,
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
            prev_dir_x: 1.0,
            prev_dir_y: 0.0,
            has_prev_dir: false,
            ball_wetness: 1.0,
            edge_accum: 0.0,
            corner_pool: 0.0,
            dab_seq: 0,
        }
    }

    #[inline]
    fn hash_signed(stroke_id: u64, seq: u64, salt: u64) -> f32 {
        let mut z = stroke_id
            .wrapping_mul(0x9E37_79B9_7F4A_7C15)
            .wrapping_add(seq.wrapping_mul(0xBF58_476D_1CE4_E5B9))
            ^ salt;
        z = (z ^ (z >> 30)).wrapping_mul(0xBF58_476D_1CE4_E5B9);
        z = (z ^ (z >> 27)).wrapping_mul(0x94D0_49BB_1331_11EB);
        z = z ^ (z >> 31);
        let u01 = ((z >> 40) as u32) as f32 / ((1u32 << 24) as f32);
        u01 * 2.0 - 1.0
    }

    #[inline]
    fn value_noise_1d(stroke_id: u64, x: f32, salt: u64) -> f32 {
        let cell = x.floor();
        let f = x - cell;
        let u = f * f * (3.0 - 2.0 * f);
        let i0 = cell as i64 as u64;
        let i1 = i0.wrapping_add(1);
        let a = Self::hash_signed(stroke_id, i0, salt) * 0.5 + 0.5;
        let b = Self::hash_signed(stroke_id, i1, salt) * 0.5 + 0.5;
        a + (b - a) * u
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

        let eff_flow = if self.properties.engine_mode() == 1 {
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
    #[allow(clippy::too_many_arguments)]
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
        skip_factor: f32,
        pool_factor: f32,
        dir_x: f32,
        dir_y: f32,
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
        out_slice[offset + 12] = skip_factor;
        out_slice[offset + 13] = pool_factor;
        out_slice[offset + 14] = dir_x;
        out_slice[offset + 15] = dir_y;
    }

    /// Begins a new stroke and outputs the initial anchor dab into the circular ring buffer.
    pub fn start_stroke_ring(
        &mut self,
        world_x: f32,
        world_y: f32,
        pressure: f32,
        event_time_millis: i64,
        tilt: f32,
        tip_angle: i32,
        base_slice: &mut [f32],
        head_index: u64,
        capacity: usize,
    ) -> usize {
        self.last_tip_angle = tip_angle;
        self.is_stroke_active = true;
        self.current_stroke_id += 1;
        self.last_x = world_x;
        self.last_y = world_y;
        self.raw_last_x = world_x;
        self.raw_last_y = world_y;
        self.last_event_time_millis = event_time_millis;
        self.tan_x = 0.0;
        self.tan_y = 0.0;
        self.has_prev_tangent = false;
        self.prev_dir_x = 1.0;
        self.prev_dir_y = 0.0;
        self.has_prev_dir = false;
        self.last_velocity_norm = 0.0;
        self.edge_accum = 0.0;
        self.corner_pool = 0.0;
        self.dab_seq = 1;

        let clamped_p = if pressure <= 0.001 { 0.05 } else { pressure.clamp(0.01, 1.0) };
        let (eff_size, eff_alpha, eff_hardness, eff_flow) = self.evaluate_dynamics(clamped_p, 0.0);
        self.last_raw_p = clamped_p;
        self.last_size_p = eff_size;
        self.last_alpha = eff_alpha;
        self.last_hardness = eff_hardness;
        self.last_flow = eff_flow;
        self.distance_from_last_dab = 0.0;
        self.total_arc_length = 0.0;
        self.raw_vel_x = 0.0;
        self.raw_vel_y = 0.0;

        let skip_k = if self.properties.is_eraser { 0.0 } else { self.properties.skip.clamp(0.0, 1.0) };
        let pool_k = if self.properties.is_eraser { 0.0 } else { self.properties.pooling.clamp(0.0, 1.0) };
        // Cold/dry start: static friction prevents full ink film on the first roll
        self.ball_wetness = if skip_k > 0.001 {
            (1.0 - skip_k * (0.58 * (1.0 - 0.65 * clamped_p))).clamp(0.15, 1.0)
        } else {
            1.0
        };
        let start_skip = ((1.0 - self.ball_wetness) * 1.15).clamp(0.0, 1.0);
        let start_pool = (pool_k * (0.28 + 0.34 * clamped_p)).clamp(0.0, 1.0);

        let clamped_tilt = tilt.clamp(0.0, 1.0);
        self.last_tilt = clamped_tilt;
        self.last_tilt_scale = self.compute_tilt_scale(clamped_tilt);

        let base_radius = (self.properties.min_radius).max((self.properties.size * 0.5) * self.last_size_p * self.last_tilt_scale);
        let radius = (self.properties.min_radius).max(base_radius * (1.0 + 0.30 * start_pool));
        let alpha = (self.last_alpha + (1.0 - self.last_alpha) * 0.45 * start_pool).clamp(0.001, 1.0);
        let flow = (self.last_flow * (1.0 + 0.45 * start_pool) * (1.0 - 0.48 * start_skip)).clamp(0.0, 1.0);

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
                alpha,
                self.properties.color_rgb,
                self.last_hardness,
                self.properties.brush_mode | (tip_angle << 16),
                self.last_raw_p,
                clamped_tilt,
                self.properties.is_eraser,
                flow,
                0.0,
                start_skip,
                start_pool,
                1.0,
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
        self.start_stroke_ring(world_x, world_y, pressure, event_time_millis, tilt, 0, out_slice, 0, cap)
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
        tip_angle: i32,
        base_slice: &mut [f32],
        head_index: u64,
        capacity: usize,
    ) -> usize {
        if !self.is_stroke_active {
            return self.start_stroke_ring(world_x, world_y, pressure, event_time_millis, tilt, tip_angle, base_slice, head_index, capacity);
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

        self.raw_last_x = world_x;
        self.raw_last_y = world_y;

        let raw_p = target_raw_p;
        let prev_raw_p = self.last_raw_p;
        let prev_size_p = self.last_size_p;
        let prev_alpha = self.last_alpha;
        let prev_hardness = self.last_hardness;
        let prev_flow = self.last_flow;

        let (current_size_p, current_alpha, current_hardness, current_flow) =
            self.evaluate_dynamics(raw_p, current_v_norm);

        self.last_raw_p = raw_p;
        self.last_size_p = current_size_p;
        self.last_alpha = current_alpha;
        self.last_hardness = current_hardness;
        self.last_flow = current_flow;

        let p1_x = self.last_x;
        let p1_y = self.last_y;
        let p2_x = target_x;
        let p2_y = target_y;
        let dx = p2_x - p1_x;
        let dy = p2_y - p1_y;
        let chord_dist = dx.hypot(dy);

        // Bits 16..27 carry clockwise tenths of a degree in canvas coordinates.
        // Interpolate across the seam on the short arc (359 to 1 goes through 0).
        let start_angle = self.last_tip_angle;
        let angle_delta = (tip_angle - start_angle + 1800).rem_euclid(3600) - 1800;
        self.last_tip_angle = tip_angle;

        if chord_dist < 0.001 {
            return 0;
        }

        let clamped_tilt = target_tilt;
        let current_tilt_scale = self.compute_tilt_scale(clamped_tilt);
        let prev_tilt_scale = self.last_tilt_scale;
        self.last_tilt = clamped_tilt;
        self.last_tilt_scale = current_tilt_scale;

        // Spline vs Linear setup
        let (a_x, a_y, b_x, b_y, c_x, c_y, d_x, d_y, seg_dist) = if self.properties.stabilizer > 0.001 {
            let (mut t1_x, mut t1_y) = if self.has_prev_tangent {
                (self.tan_x, self.tan_y)
            } else {
                (dx, dy)
            };
            let (mut t2_x, mut t2_y) = (dx, dy);

            // Monotone tangent tension clamping to prevent overshoot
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

            let ax = 2.0 * p1_x - 2.0 * p2_x + t1_x + t2_x;
            let ay = 2.0 * p1_y - 2.0 * p2_y + t1_y + t2_y;
            let bx = -3.0 * p1_x + 3.0 * p2_x - 2.0 * t1_x - t2_x;
            let by = -3.0 * p1_y + 3.0 * p2_y - 2.0 * t1_y - t2_y;
            let cx = t1_x;
            let cy = t1_y;
            let dx_c = p1_x;
            let dy_c = p1_y;

            let mid_x = ((ax * 0.5 + bx) * 0.5 + cx) * 0.5 + dx_c;
            let mid_y = ((ay * 0.5 + by) * 0.5 + cy) * 0.5 + dy_c;
            let arc_len = (mid_x - p1_x).hypot(mid_y - p1_y) + (p2_x - mid_x).hypot(p2_y - mid_y);

            (ax, ay, bx, by, cx, cy, dx_c, dy_c, chord_dist.max(arc_len))
        } else {
            self.has_prev_tangent = false;
            (0.0, 0.0, 0.0, 0.0, dx, dy, p1_x, p1_y, chord_dist)
        };

        let avg_size_p = (prev_size_p + current_size_p) * 0.5;
        let avg_tilt_scale = (prev_tilt_scale + current_tilt_scale) * 0.5;
        let radius = (self.properties.min_radius).max((self.properties.size * 0.5) * avg_size_p * avg_tilt_scale);
        let step_size = 0.8_f32.max(radius * self.properties.spacing * 2.0);

        let dir_x = dx / chord_dist;
        let dir_y = dy / chord_dist;
        let pool_k = if self.properties.is_eraser { 0.0 } else { self.properties.pooling.clamp(0.0, 1.0) };
        let skip_k = if self.properties.is_eraser { 0.0 } else { self.properties.skip.clamp(0.0, 1.0) };
        let jitter_k = if self.properties.is_eraser { 0.0 } else { self.properties.jitter.clamp(0.0, 1.0) };

        // Sharp direction changes & reversals discharge accumulated ink around the ball socket
        let mut turn_pool = 0.0_f32;
        if self.has_prev_dir && pool_k > 0.001 {
            let dot = (self.prev_dir_x * dir_x + self.prev_dir_y * dir_y).clamp(-1.0, 1.0);
            if dot < 0.35 {
                let sharpness = ((0.35 - dot) / 1.35).clamp(0.0, 1.0);
                let sharpness_sq = sharpness * sharpness;
                let load = 0.35 + 0.65 * self.edge_accum;
                turn_pool = (pool_k * sharpness_sq * load * 1.15).clamp(0.0, 1.0);
                self.edge_accum *= 1.0 - 0.72 * sharpness_sq;
            }
        }
        self.prev_dir_x = dir_x;
        self.prev_dir_y = dir_y;
        self.has_prev_dir = true;

        // Socket collar buildup along rolling distance; fuels corner reversal beads and
        // rare aperiodic micro-clinkers (avoiding metronomic polka dots on straight strokes).
        if pool_k > 0.001 {
            let prev_bucket = (self.total_arc_length / (self.properties.size.max(4.0) * 62.0)) as u64;
            let next_bucket = ((self.total_arc_length + seg_dist) / (self.properties.size.max(4.0) * 62.0)) as u64;
            let accum_gain = (seg_dist / (self.properties.size.max(4.0) * 32.0)) * (0.4 + 0.6 * raw_p);
            self.edge_accum = (self.edge_accum + accum_gain).clamp(0.0, 1.0);
            if next_bucket > prev_bucket && pool_k > 0.35 && self.edge_accum > 0.90 && raw_p > 0.35 {
                let gate = Self::hash_signed(
                    self.current_stroke_id as u64,
                    next_bucket,
                    0x517C_C1B7_2722_0A95,
                ) * 0.5 + 0.5;
                if gate > 0.80 {
                    let clinker = (pool_k * 0.28).clamp(0.0, 0.35);
                    turn_pool = turn_pool.max(clinker);
                    self.edge_accum = 0.45;
                }
            }
        }

        // Low-speed dwell pooling (hesitation / resting before moving)
        let dwell_pool = if current_v_norm < 0.14 && pool_k > 0.001 {
            let dwell = ((0.14 - current_v_norm) / 0.14).clamp(0.0, 1.0);
            (pool_k * dwell * dwell * 0.52 * (0.4 + 0.6 * raw_p)).clamp(0.0, 1.0)
        } else {
            0.0
        };
        self.corner_pool = self.corner_pool.max(turn_pool);
        let pool_decay_dist = (self.properties.size.max(4.0) * 0.95).max(3.5);

        // Ball-wetness reservoir: rapid spin over paper distance starves the ink film;
        // slow/firm rolling refills it. Driven primarily by distance traveled while fast
        // so quick 500-800 px flicks (~50-70 ms) actually railroad like a real ballpoint.
        if skip_k > 0.001 {
            let dry_start_len = (self.properties.size * (1.2 + 2.4 * skip_k)).clamp(10.0, 42.0);
            let speed_starve = ((current_v_norm - 0.14).max(0.0) / 0.86).clamp(0.0, 1.0);
            let low_p_factor = (1.15 - 0.72 * raw_p).clamp(0.28, 1.15);
            let dist_drain = (screen_dist as f32 / 340.0) * speed_starve * low_p_factor * skip_k * 1.65;
            let time_drain = speed_starve * low_p_factor * skip_k * (dt_seconds as f32 * 2.4);
            let drain = dist_drain + time_drain;
            let refill = if self.total_arc_length < dry_start_len {
                (seg_dist / dry_start_len.max(1.0)) * (0.55 + 0.85 * raw_p)
            } else {
                (1.0 - speed_starve * 0.78) * (0.45 + 0.90 * raw_p) * (dt_seconds as f32 * 4.5)
            };
            self.ball_wetness = (self.ball_wetness - drain + refill).clamp(0.10, 1.0);
        } else {
            self.ball_wetness = 1.0;
        }

        let mut d = step_size - self.distance_from_last_dab;
        let mut last_placed_d = -1.0_f32;
        let mut dabs_written = 0;
        let arc_base = self.total_arc_length;

        while d <= seg_dist && dabs_written < capacity {
            let dab_arc = arc_base + d;
            let u = (d / seg_dist).clamp(0.0, 1.0);
            let ix = ((a_x * u + b_x) * u + c_x) * u + d_x;
            let iy = ((a_y * u + b_y) * u + c_y) * u + d_y;
            let ip_size = prev_size_p + (current_size_p - prev_size_p) * u;
            let angle = if angle_delta == 0 {
                start_angle
            } else {
                (start_angle + (angle_delta as f32 * u).round() as i32).rem_euclid(3600)
            };
            let dab_mode = self.properties.brush_mode | (angle << 16);
            let dab_alpha = prev_alpha + (current_alpha - prev_alpha) * u;
            let ip_hardness = prev_hardness + (current_hardness - prev_hardness) * u;
            let ip_flow = prev_flow + (current_flow - prev_flow) * u;
            let ip_raw_p = prev_raw_p + (raw_p - prev_raw_p) * u;
            let ip_tilt_scale = prev_tilt_scale + (current_tilt_scale - prev_tilt_scale) * u;
            let ir = (self.properties.min_radius).max((self.properties.size * 0.5) * ip_size * ip_tilt_scale);

            let tan_eval_x = (3.0 * a_x * u + 2.0 * b_x) * u + c_x;
            let tan_eval_y = (3.0 * a_y * u + 2.0 * b_y) * u + c_y;
            let tan_len = tan_eval_x.hypot(tan_eval_y);
            let (udx, udy) = if tan_len > 0.001 {
                (tan_eval_x / tan_len, tan_eval_y / tan_len)
            } else {
                (dir_x, dir_y)
            };
            let norm_x = -udy;
            let norm_y = udx;

            let pool_factor = if pool_k > 0.001 {
                let corner_u = self.corner_pool * (-(d / pool_decay_dist)).exp();
                corner_u.max(dwell_pool).clamp(0.0, 1.0)
            } else {
                0.0
            };

            let skip_factor = if skip_k > 0.001 {
                let base_starve = (1.0 - self.ball_wetness).clamp(0.0, 1.0);
                // Aperiodic 2-octave value noise over arc length eliminates metronomic bead pulsing.
                let sid = self.current_stroke_id as u64;
                let n_coarse = Self::value_noise_1d(sid, dab_arc / 95.0, 0xD1B5_4A32_D192_ED03);
                let n_fine = Self::value_noise_1d(sid, dab_arc / 37.0, 0x94D0_49BB_1331_11EB);
                let burst = n_coarse * 0.65 + n_fine * 0.35;
                let raw_skip = (base_starve * (0.65 + 0.55 * burst)).clamp(0.0, 1.0);
                (raw_skip * (1.0 - pool_factor * 0.92)).clamp(0.0, 1.0)
            } else {
                0.0
            };

            let (jx, jy, j_rad, j_flow) = if jitter_k > 0.001 {
                let sid = self.current_stroke_id as u64;
                let h_lat = Self::hash_signed(sid, self.dab_seq, 0x9E37_79B9_7F4A_7C15);
                let h_rad = Self::hash_signed(sid, self.dab_seq, 0xBF58_476D_1CE4_E5B9);
                let h_flw = Self::hash_signed(sid, self.dab_seq, 0x94D0_49BB_1331_11EB);
                let lat = h_lat * (ir * 0.28 * jitter_k);
                (norm_x * lat, norm_y * lat, 1.0 + h_rad * 0.16 * jitter_k, 1.0 + h_flw * 0.14 * jitter_k)
            } else {
                (0.0, 0.0, 1.0, 1.0)
            };
            self.dab_seq = self.dab_seq.wrapping_add(1);

            let final_x = ix + jx;
            let final_y = iy + jy;
            let final_r = (self.properties.min_radius).max(ir * j_rad * (1.0 + 0.38 * pool_factor));
            let final_alpha = (dab_alpha + (1.0 - dab_alpha) * 0.52 * pool_factor).clamp(0.001, 1.0);
            let final_flow = (ip_flow * j_flow * (1.0 + 0.55 * pool_factor) * (1.0 - 0.52 * skip_factor)).clamp(0.0, 1.0);

            if self.properties.engine_mode() == 2 && ir >= 3.0 && seg_dist > 0.001 {
                let bristle_spread = final_r * 0.45;
                let filament_r = final_r * 0.65;
                let fil_alpha = final_alpha * 0.75;

                // Center core dab
                let slot0 = (head_index as usize + dabs_written) % capacity;
                let off0 = slot0 * STRIDE_FLOATS;
                if off0 + STRIDE_FLOATS <= base_slice.len() {
                    Self::push_dab_to_slice(
                        base_slice,
                        off0,
                        final_x,
                        final_y,
                        final_r * 0.85,
                        final_alpha * 0.85,
                        self.properties.color_rgb,
                        ip_hardness,
                        dab_mode,
                        ip_raw_p,
                        clamped_tilt,
                        self.properties.is_eraser,
                        final_flow,
                        dab_arc,
                        skip_factor,
                        pool_factor,
                        udx,
                        udy,
                    );
                    dabs_written += 1;
                }

                // Left bristle filament
                if dabs_written < capacity {
                    let slot1 = (head_index as usize + dabs_written) % capacity;
                    let off1 = slot1 * STRIDE_FLOATS;
                    if off1 + STRIDE_FLOATS <= base_slice.len() {
                        let lx = final_x + norm_x * bristle_spread;
                        let ly = final_y + norm_y * bristle_spread;
                        Self::push_dab_to_slice(
                            base_slice,
                            off1,
                            lx,
                            ly,
                            filament_r,
                            fil_alpha,
                            self.properties.color_rgb,
                            ip_hardness,
                            dab_mode,
                            ip_raw_p,
                            clamped_tilt,
                            self.properties.is_eraser,
                            final_flow,
                            dab_arc,
                            skip_factor,
                            pool_factor,
                            udx,
                            udy,
                        );
                        dabs_written += 1;
                    }
                }

                // Right bristle filament
                if dabs_written < capacity {
                    let slot2 = (head_index as usize + dabs_written) % capacity;
                    let off2 = slot2 * STRIDE_FLOATS;
                    if off2 + STRIDE_FLOATS <= base_slice.len() {
                        let rx = final_x - norm_x * bristle_spread;
                        let ry = final_y - norm_y * bristle_spread;
                        Self::push_dab_to_slice(
                            base_slice,
                            off2,
                            rx,
                            ry,
                            filament_r,
                            fil_alpha,
                            self.properties.color_rgb,
                            ip_hardness,
                            dab_mode,
                            ip_raw_p,
                            clamped_tilt,
                            self.properties.is_eraser,
                            final_flow,
                            dab_arc,
                            skip_factor,
                            pool_factor,
                            udx,
                            udy,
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
                        final_x,
                        final_y,
                        final_r,
                        final_alpha,
                        self.properties.color_rgb,
                        ip_hardness,
                        dab_mode,
                        ip_raw_p,
                        clamped_tilt,
                        self.properties.is_eraser,
                        final_flow,
                        dab_arc,
                        skip_factor,
                        pool_factor,
                        udx,
                        udy,
                    );
                    dabs_written += 1;
                    last_placed_d = d;
                } else {
                    break;
                }
            }
            d += step_size;
        }

        if pool_k > 0.001 {
            self.corner_pool *= (-(seg_dist / pool_decay_dist)).exp();
        } else {
            self.corner_pool = 0.0;
        }

        if last_placed_d >= 0.0 {
            self.distance_from_last_dab = seg_dist - last_placed_d;
        } else {
            self.distance_from_last_dab += seg_dist;
        }
        self.total_arc_length = arc_base + seg_dist;

        self.last_x = target_x;
        self.last_y = target_y;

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
        self.add_point_ring(world_x, world_y, pressure, event_time_millis, tilt, 0, out_slice, 0, cap)
    }

    /// Ends the stroke cleanly at the current stabilized tip position without appending
    /// an artificial catch-up tail segment to the raw pointer lift location.
    /// When `pooling > 0` and the stylus paused/slowed rather than flicking off, emits a
    /// single pooling bead at the resting contact point.
    pub fn end_stroke_ring(
        &mut self,
        base_slice: &mut [f32],
        head_index: u64,
        capacity: usize,
    ) -> usize {
        if !self.is_stroke_active {
            return 0;
        }

        let mut written = 0;
        let pool_k = if self.properties.is_eraser { 0.0 } else { self.properties.pooling.clamp(0.0, 1.0) };
        if pool_k > 0.01 && self.last_velocity_norm < 0.25 && self.total_arc_length > 0.5 && capacity > 0 {
            let slowness = ((0.25 - self.last_velocity_norm) / 0.25).clamp(0.0, 1.0);
            let lift_pool = (pool_k * (0.40 + 0.60 * self.edge_accum) * (0.35 + 0.65 * slowness) * 1.15).clamp(0.0, 1.0);
            let base_r = (self.properties.min_radius).max((self.properties.size * 0.5) * self.last_size_p * self.last_tilt_scale);
            let bead_r = (self.properties.min_radius).max(base_r * (1.0 + 0.42 * lift_pool));
            let bead_alpha = (self.last_alpha + (1.0 - self.last_alpha) * 0.58 * lift_pool).clamp(0.001, 1.0);
            let bead_flow = (self.last_flow * (1.0 + 0.65 * lift_pool)).clamp(0.0, 1.0);
            let slot = (head_index as usize) % capacity;
            let offset = slot * STRIDE_FLOATS;
            if offset + STRIDE_FLOATS <= base_slice.len() {
                Self::push_dab_to_slice(
                    base_slice,
                    offset,
                    self.last_x,
                    self.last_y,
                    bead_r,
                    bead_alpha,
                    self.properties.color_rgb,
                    self.last_hardness,
                    self.properties.brush_mode | (self.last_tip_angle << 16),
                    self.last_raw_p,
                    self.last_tilt,
                    self.properties.is_eraser,
                    bead_flow,
                    self.total_arc_length,
                    0.0,
                    lift_pool,
                    self.prev_dir_x,
                    self.prev_dir_y,
                );
                written = 1;
            }
        }

        self.is_stroke_active = false;
        self.distance_from_last_dab = 0.0;
        self.total_arc_length = 0.0;
        self.raw_vel_x = 0.0;
        self.raw_vel_y = 0.0;
        self.last_event_time_millis = 0;
        self.has_prev_tangent = false;
        self.has_prev_dir = false;
        self.last_velocity_norm = 0.0;
        self.ball_wetness = 1.0;
        self.edge_accum = 0.0;
        self.corner_pool = 0.0;
        written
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
    // Keep the stamp index in bits 8..15 on output, but select dynamics by the low byte.
    #[inline]
    fn engine_mode(&self) -> i32 {
        self.brush_mode & 0xff
    }

    #[inline]
    pub fn brush_mode_is_tilt(&self) -> bool {
        self.engine_mode() == 1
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
        let c1 = engine.start_stroke_ring(0.0, 0.0, 0.5, 1000, 0.0, 0, &mut ring, 6, CAP);
        assert_eq!(c1, 1);
        assert_eq!(ring[6 * STRIDE_FLOATS], 0.0); // placed at slot 6

        // Add point with head 7 (should place dabs wrapping from slot 7 to 0, 1, 2...)
        let c2 = engine.add_point_ring(50.0, 0.0, 0.5, 1016, 0.0, 0, &mut ring, 7, CAP);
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

        // End stroke stops cleanly at current stabilized point without drawing a catch-up segment
        let mut end_out = [0.0f32; STRIDE_FLOATS * 50];
        let c3 = engine.end_stroke(&mut end_out);
        assert_eq!(c3, 0, "Expected zero trailing dabs on streamline lift");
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
    fn test_ballpoint_dry_start_and_fast_starvation() {
        let mut props = BrushProperties::default();
        props.brush_mode = 1;
        props.size = 6.0;
        props.spacing = 0.12;
        props.skip = 0.60;
        let mut engine = BrushEngine::new(props);
        let mut out = [0.0f32; STRIDE_FLOATS * 256];

        // Light touchdown produces cold/dry start skip factor > 0
        let c0 = engine.start_stroke(0.0, 0.0, 0.15, 0, 0.0, &mut out);
        assert_eq!(c0, 1);
        let start_skip = out[12];
        assert!(start_skip > 0.2, "Expected dry start skip > 0.2, got {}", start_skip);

        // Slow firm stroke refills ball wetness and drops skip
        let mut last_skip_firm = 1.0;
        for i in 1..=10 {
            let c = engine.add_point(i as f32 * 5.0, 0.0, 0.95, i * 25, 0.0, &mut out);
            if c > 0 {
                last_skip_firm = out[(c - 1) * STRIDE_FLOATS + 12];
            }
        }
        assert!(last_skip_firm < start_skip, "Expected slow firm stroke to recover from dry start: start={}, end={}", start_skip, last_skip_firm);

        // Rapid light cross-hatching stroke starves the ball again
        let mut max_skip_fast = 0.0_f32;
        for i in 1..=12 {
            let c = engine.add_point(50.0 + i as f32 * 60.0, 0.0, 0.15, 250 + i * 10, 0.0, &mut out);
            for j in 0..c {
                max_skip_fast = max_skip_fast.max(out[j * STRIDE_FLOATS + 12]);
            }
        }
        assert!(max_skip_fast > 0.2, "Expected rapid light stroke to induce starvation skip, got {}", max_skip_fast);
    }

    #[test]
    fn test_ballpoint_reversal_pooling_and_flick_vs_slow_lift() {
        let mut props = BrushProperties::default();
        props.brush_mode = 1;
        props.size = 8.0;
        props.opacity = 0.6;
        props.spacing = 0.12;
        props.pooling = 0.70;
        let mut engine = BrushEngine::new(props);
        let mut out = [0.0f32; STRIDE_FLOATS * 256];

        engine.start_stroke(0.0, 0.0, 0.7, 0, 0.0, &mut out);
        let mut straight_pool = 0.0_f32;
        let mut straight_r = 0.0_f32;
        for i in 1..=8 {
            let c = engine.add_point(i as f32 * 10.0, 0.0, 0.7, i * 16, 0.0, &mut out);
            if c > 0 {
                straight_pool = out[(c - 1) * STRIDE_FLOATS + 13];
                straight_r = out[(c - 1) * STRIDE_FLOATS + 2];
            }
        }

        // Sharp 180-degree reversal triggers pooling bead
        let c_rev = engine.add_point(70.0, 0.0, 0.7, 150, 0.0, &mut out);
        assert!(c_rev > 0);
        let rev_pool = out[13];
        let rev_r = out[2];
        let dir_x = out[14];
        let dir_y = out[15];
        assert!(rev_pool > straight_pool + 0.15, "Expected reversal pool spike: straight={}, rev={}", straight_pool, rev_pool);
        assert!(rev_r > straight_r, "Expected reversal bead radius expansion: straight={}, rev={}", straight_r, rev_r);
        assert!(dir_x < -0.9 && dir_y.abs() < 0.1, "Expected unit travel dir (-1, 0), got ({}, {})", dir_x, dir_y);

        // Slow stop emits exactly 1 lift pooling bead
        engine.add_point(69.5, 0.0, 0.7, 250, 0.0, &mut out);
        engine.add_point(69.0, 0.0, 0.7, 350, 0.0, &mut out);
        let c_slow_end = engine.end_stroke(&mut out);
        assert_eq!(c_slow_end, 1, "Expected slow lift to emit 1 pooling bead");
        assert!(out[13] > 0.1);

        // Fast flick emits zero lift bead
        engine.start_stroke(0.0, 0.0, 0.7, 0, 0.0, &mut out);
        for i in 1..=8 {
            engine.add_point(i as f32 * 50.0, 0.0, 0.7, i * 10, 0.0, &mut out);
        }
        let c_fast_end = engine.end_stroke(&mut out);
        assert_eq!(c_fast_end, 0, "Expected fast flick lift to emit no pooling bead");
    }

    #[test]
    fn test_jitter_is_deterministic_and_eraser_ignores_ballpoint_effects() {
        let mut props = BrushProperties::default();
        props.brush_mode = 1;
        props.size = 12.0;
        props.spacing = 0.2;
        props.jitter = 0.50;
        let mut engine = BrushEngine::new(props.clone());
        let mut out1 = [0.0f32; STRIDE_FLOATS * 100];
        engine.start_stroke(0.0, 0.0, 0.8, 0, 0.0, &mut out1);
        let c1 = engine.add_point(60.0, 0.0, 0.8, 16, 0.0, &mut out1);
        assert!(c1 > 2);
        let has_lateral_jitter = (0..c1).any(|i| out1[i * STRIDE_FLOATS + 1].abs() > 0.01);
        assert!(has_lateral_jitter, "Expected jitter to displace dab Y perpendicular to X travel");
        engine.end_stroke(&mut out1);

        // Fresh engine with same stroke id yields identical displaced coordinates
        let mut engine2 = BrushEngine::new(props.clone());
        let mut out2 = [0.0f32; STRIDE_FLOATS * 100];
        engine2.start_stroke(0.0, 0.0, 0.8, 0, 0.0, &mut out2);
        let c2 = engine2.add_point(60.0, 0.0, 0.8, 16, 0.0, &mut out2);
        assert_eq!(c1, c2);
        assert!((out1[1] - out2[1]).abs() < 1e-6);

        // Eraser suppresses pooling, skip, and jitter cleanly
        props.is_eraser = true;
        props.pooling = 1.0;
        props.skip = 1.0;
        props.jitter = 1.0;
        let mut eraser = BrushEngine::new(props);
        let mut eout = [0.0f32; STRIDE_FLOATS * 100];
        eraser.start_stroke(0.0, 0.0, 0.5, 0, 0.0, &mut eout);
        assert_eq!(eout[12], 0.0);
        assert_eq!(eout[13], 0.0);
        let ce = eraser.add_point(40.0, 0.0, 0.5, 16, 0.0, &mut eout);
        assert!(ce > 0);
        for i in 0..ce {
            assert_eq!(eout[i * STRIDE_FLOATS + 1], 0.0);
            assert_eq!(eout[i * STRIDE_FLOATS + 12], 0.0);
            assert_eq!(eout[i * STRIDE_FLOATS + 13], 0.0);
        }
    }
}

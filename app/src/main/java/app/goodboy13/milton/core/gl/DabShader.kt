package app.goodboy13.milton.core.gl

import android.opengl.GLES30
import android.util.Log
import app.goodboy13.milton.core.brush.BrushTip
import app.goodboy13.milton.core.brush.TipMasks
import app.goodboy13.milton.core.brush.TipRotation
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * High-performance GPU shader for stamping anti-aliased brush tips.
 * Supports programmable GL_EXT_shader_framebuffer_fetch with intra-stroke
 * accumulation to fuse overlapping dabs into a continuous stroke ribbon.
 * Gracefully falls back to standard blending if framebuffer fetch is unavailable.
 */
class DabShader {

    private data class ProgramHandles(
        val programId: Int,
        val uProjectionLoc: Int,
        val uCenterLoc: Int,
        val uRadiusLoc: Int,
        val uColorLoc: Int,
        val uHardnessLoc: Int,
        val uBrushModeLoc: Int,
        val uTipLoc: Int,
        val uTipAxisLoc: Int,
        val uMasksLoc: Int,
        val uPressureLoc: Int,
        val uWorldOffsetLoc: Int,
        val uIsEraserLoc: Int,
        val uGrainTypeLoc: Int,
        val uGrainScaleLoc: Int,
        val uGrainDepthLoc: Int,
        val uGrainRotationLoc: Int,
        val uParticleNoiseLoc: Int,
        val uMinDensityLoc: Int,
        val uMaxDensityLoc: Int,
        val uFlowLoc: Int,
        val uWetnessLoc: Int,
        val uMultiplyLoc: Int,
        val uArcLengthLoc: Int,
        val uMaxEnvelopeLoc: Int,
        val uAaScaleLoc: Int,
        val uQuadPadLoc: Int,
        val uPaperBiteLoc: Int,
        val uSkipFactorLoc: Int,
        val uPoolFactorLoc: Int,
        val uTravelAxisLoc: Int,
        val uImpastoLoc: Int
    ) {
        companion object {
            fun fromProgram(programId: Int): ProgramHandles = ProgramHandles(
                programId = programId,
                uProjectionLoc = GLES30.glGetUniformLocation(programId, "uProjection"),
                uCenterLoc = GLES30.glGetUniformLocation(programId, "uCenter"),
                uRadiusLoc = GLES30.glGetUniformLocation(programId, "uRadius"),
                uColorLoc = GLES30.glGetUniformLocation(programId, "uColor"),
                uHardnessLoc = GLES30.glGetUniformLocation(programId, "uHardness"),
                uTipAxisLoc = GLES30.glGetUniformLocation(programId, "uTipAxis"),
                uTipLoc = GLES30.glGetUniformLocation(programId, "uTip"),
                uMasksLoc = GLES30.glGetUniformLocation(programId, "uMasks"),
                uBrushModeLoc = GLES30.glGetUniformLocation(programId, "uBrushMode"),
                uPressureLoc = GLES30.glGetUniformLocation(programId, "uPressure"),
                uWorldOffsetLoc = GLES30.glGetUniformLocation(programId, "uWorldOffset"),
                uIsEraserLoc = GLES30.glGetUniformLocation(programId, "uIsEraser"),
                uGrainTypeLoc = GLES30.glGetUniformLocation(programId, "uGrainType"),
                uGrainScaleLoc = GLES30.glGetUniformLocation(programId, "uGrainScale"),
                uGrainDepthLoc = GLES30.glGetUniformLocation(programId, "uGrainDepth"),
                uGrainRotationLoc = GLES30.glGetUniformLocation(programId, "uGrainRotation"),
                uParticleNoiseLoc = GLES30.glGetUniformLocation(programId, "uParticleNoise"),
                uMinDensityLoc = GLES30.glGetUniformLocation(programId, "uMinDensity"),
                uMaxDensityLoc = GLES30.glGetUniformLocation(programId, "uMaxDensity"),
                uFlowLoc = GLES30.glGetUniformLocation(programId, "uFlow"),
                uWetnessLoc = GLES30.glGetUniformLocation(programId, "uWetness"),
                uMultiplyLoc = GLES30.glGetUniformLocation(programId, "uMultiply"),
                uArcLengthLoc = GLES30.glGetUniformLocation(programId, "uArcLength"),
                uMaxEnvelopeLoc = GLES30.glGetUniformLocation(programId, "uMaxEnvelope"),
                uAaScaleLoc = GLES30.glGetUniformLocation(programId, "uAaScale"),
                uQuadPadLoc = GLES30.glGetUniformLocation(programId, "uQuadPad"),
                uPaperBiteLoc = GLES30.glGetUniformLocation(programId, "uPaperBite"),
                uSkipFactorLoc = GLES30.glGetUniformLocation(programId, "uSkipFactor"),
                uPoolFactorLoc = GLES30.glGetUniformLocation(programId, "uPoolFactor"),
                uTravelAxisLoc = GLES30.glGetUniformLocation(programId, "uTravelAxis"),
                uImpastoLoc = GLES30.glGetUniformLocation(programId, "uImpasto")
            )
        }
    }

    private var programId: Int = 0
    private var mrtProgramId: Int = 0
    private var paintMrtProgramId: Int = 0
    private var standardHandles: ProgramHandles? = null
    private var mrtHandles: ProgramHandles? = null
    private var paintMrtHandles: ProgramHandles? = null
    private var activeHandles: ProgramHandles? = null
    private var maskTexture = 0
    private var vaoId: Int = 0
    private var vboId: Int = 0

    // Per-batch uniform state cache to avoid redundant glUniform calls across consecutive dabs
    private var hasCachedUniforms: Boolean = false
    private var cachedWorldOffsetX: Float = Float.NaN
    private var cachedWorldOffsetY: Float = Float.NaN
    private var cachedColorRgb: Int = 0
    private var cachedAlpha: Float = Float.NaN
    private var cachedHardness: Float = Float.NaN
    private var cachedBrushMode: Int = Int.MIN_VALUE
    private var cachedPressure: Float = Float.NaN
    private var cachedFlow: Float = Float.NaN
    private var cachedArcLength: Float = Float.NaN
    private var cachedIsEraser: Int = Int.MIN_VALUE
    private var cachedSkipFactor: Float = Float.NaN
    private var cachedPoolFactor: Float = Float.NaN
    private var cachedDirX: Float = Float.NaN
    private var cachedDirY: Float = Float.NaN

    var grainType: Int = 1
    var grainScale: Float = 1.0f
    var grainDepth: Float = 0.60f
    var grainRotation: Float = 0.0f
    var particleNoise: Float = 0.35f
    var minDensity: Float = 0.24f
    var maxDensity: Float = 0.60f
    var wetness: Float = 0.0f
        private set
    var multiply: Float = 0.0f
        private set
    var paperBite: Float = 0.0f
        private set
    var colorMix: Float = 0.0f
        private set
    var impasto: Float = 0.0f
        private set

    var usesFramebufferFetch: Boolean = false
        private set
    var usesMrtFetch: Boolean = false
        private set
    var usesPaintMrtFetch: Boolean = false
        private set

    fun setGrainParams(type: Int, scale: Float, depth: Float, rotationDeg: Float = 0.0f) {
        grainType = type
        grainScale = scale
        grainDepth = depth
        grainRotation = rotationDeg
    }

    fun setPhysicalParams(particleNoise: Float, minDensity: Float, maxDensity: Float) {
        this.particleNoise = particleNoise
        this.minDensity = minDensity
        this.maxDensity = maxDensity
    }

    fun setWetness(wetness: Float) {
        this.wetness = wetness.coerceIn(0.0f, 1.0f)
    }

    fun setMultiply(multiply: Float) {
        this.multiply = multiply.coerceIn(0.0f, 1.0f)
    }

    fun setPaperBite(paperBite: Float) {
        this.paperBite = paperBite.coerceIn(0.0f, 1.0f)
    }

    fun setColorMix(colorMix: Float) {
        this.colorMix = colorMix.coerceIn(0.0f, 1.0f)
    }

    fun setImpasto(impasto: Float) {
        this.impasto = impasto.coerceIn(0.0f, 1.0f)
    }

    fun initGl() {
        val vertexShaderCode = """
            #version 300 es
            precision highp float;
            precision highp int;
            layout(location = 0) in vec2 aPosition; // Unit quad [-1..1, -1..1]
            uniform mat4 uProjection;
            uniform vec2 uCenter;
            uniform float uRadius;
            uniform float uQuadPad;
            uniform vec2 uWorldOffset;
            out vec2 vLocalCoord;
            out vec2 vWorldPos;
            out vec2 vDabCenter;
            out float vRadius;
            void main() {
                vDabCenter = uWorldOffset + uCenter;
                vRadius = uRadius;
                float quadRadius = uRadius + uQuadPad;
                vLocalCoord = aPosition * (quadRadius / uRadius);
                vec2 worldPos = uCenter + aPosition * quadRadius;
                vWorldPos = uWorldOffset + worldPos;
                gl_Position = uProjection * vec4(worldPos, 0.0, 1.0);
            }
        """.trimIndent()

        val commonInputsAndUniforms = """
            in vec2 vLocalCoord;
            in vec2 vWorldPos;
            in vec2 vDabCenter;
            in float vRadius;

            uniform vec4 uColor;
            uniform float uHardness;
            uniform highp sampler2DArray uMasks;
            uniform int uTip;
            uniform vec2 uTipAxis;
            uniform int uBrushMode; // 0 = Pen, 1 = Pencil, 2 = Paintbrush
            uniform float uPressure;
            uniform int uIsEraser;
            uniform int uGrainType;
            uniform float uGrainScale;
            uniform float uGrainDepth;
            uniform float uGrainRotation;
            uniform float uParticleNoise;
            uniform float uMinDensity;
            uniform float uMaxDensity;
            uniform float uFlow;
            uniform float uWetness;
            uniform float uMultiply;
            uniform float uArcLength;
            uniform int uMaxEnvelope;
            uniform float uAaScale;
            uniform float uPaperBite;
            uniform float uSkipFactor;
            uniform float uPoolFactor;
            uniform vec2 uTravelAxis;
            uniform float uImpasto;
        """.trimIndent()

        val commonDabAlphaEval = """
                vec2 pixelCoord = floor(vWorldPos + vec2(0.01));
                vec2 local = vLocalCoord;
                if (uBrushMode == 1) {
                    local = (pixelCoord + vec2(0.5) - vDabCenter) / vRadius;
                }
                float dist = length(local);
                float pigment = 1.0;
                if (uTip != 0) {
                    // Inverse-rotate only the tip. Paper and pigment pores stay in world space.
                    vec2 uv = vec2(dot(local, uTipAxis), dot(local, vec2(-uTipAxis.y, uTipAxis.x)));
                    vec2 mask = texture(uMasks, vec3(uv * 0.5 + 0.5, float(uTip))).rg;
                    // Below a few pixels, a thin chisel can fall between pixel centers.
                    float detail = smoothstep(1.0, 3.0, vRadius);
                    dist = mix(dist, max(dist, mask.r * ${TipMasks.DISTANCE_RANGE}), detail);
                    pigment = mix(1.0, mask.g, detail);
                }

                // Exact isotropic Euclidean derivative computed in uniform control flow (before discard).
                // Tile FBO passes uAaScale = 1.0; screen front buffer passes max(1.0, zoom) so live
                // edges match committed world-space tiles resampled onto the display at every zoom.
                float rawGrad;
                if (uBrushMode == 1) {
                    float contDist = length(vLocalCoord);
                    if (uTip != 0) {
                        vec2 uvC = vec2(dot(vLocalCoord, uTipAxis), dot(vLocalCoord, vec2(-uTipAxis.y, uTipAxis.x)));
                        float dC = texture(uMasks, vec3(uvC * 0.5 + 0.5, float(uTip))).r * ${TipMasks.DISTANCE_RANGE};
                        float detC = smoothstep(1.0, 3.0, vRadius);
                        contDist = mix(contDist, max(contDist, dC), detC);
                    }
                    rawGrad = length(vec2(dFdx(contDist), dFdy(contDist)));
                } else {
                    rawGrad = length(vec2(dFdx(dist), dFdy(dist)));
                }
                float grad = max(rawGrad * uAaScale, 0.5 / max(vRadius, 0.5));
                float aa = grad * 0.625;
                if (dist > 1.0 + aa) discard;

                float dabAlpha = 0.0;
                float paintSurfaceCap = 1.0;
                float paintHeightVal = 0.0;
                float paintEdgeVal = 0.0;
                if (uBrushMode == 1) {
$GRAPHITE_PHYSICS_GLSL
                } else if (uBrushMode == 2) {
                    // Paint engine: smooth sub-pixel anti-aliased tip, cotton granulation when wet,
                    // pressure-driven dry-brush scumbling when dry, and continuous bristle relief.
                    float rawTooth = 0.5;
                    if (uGrainDepth > 0.005 || uWetness > 0.005 || uImpasto > 0.005) {
                        rawTooth = evaluatePaperGrain(vWorldPos, uGrainType, uGrainScale, uGrainRotation);
                    }
                    float effectiveDist = dist;
                    if (uWetness > 0.005) {
                        // Strictly inward capillary feathering prevents any clipped rim at dist = 1.0 + aa.
                        float wetBleed = rawTooth * 0.22 * uWetness * (0.35 + 0.65 * uGrainDepth);
                        effectiveDist = mix(dist, dist + wetBleed, smoothstep(0.45, 0.95, dist));
                    }
                    float edge;
                    if (uHardness < 0.5) {
                        float soft = 1.0 - smoothstep(0.0, 1.0 + aa, effectiveDist);
                        float gamma = mix(2.4, 1.0, uHardness * 2.0);
                        edge = pow(max(soft, 0.0), gamma);
                    } else {
                        edge = 1.0 - smoothstep(min(uHardness, 1.0 - aa), 1.0 + aa, effectiveDist);
                    }
                    paintEdgeVal = edge;

                    float pressFill = smoothstep(0.10, 0.88, clamp(uPressure, 0.0, 1.0));
                    float grainMask = 1.0;
                    if (uGrainDepth > 0.005) {
                        if (uWetness > 0.05) {
                            // Wet pigment settles into microscopic paper valleys (granulation).
                            float valleyTooth = 1.0 - rawTooth * 0.88;
                            float granDepth = uGrainDepth * (0.45 + 0.55 * uWetness);
                            grainMask = clamp(mix(1.0, 0.42 + 0.78 * valleyTooth, granDepth), 0.14, 1.0);
                            paintSurfaceCap = clamp(mix(1.0, 0.56 + 0.54 * valleyTooth, granDepth * 0.72), 0.22, 1.0);
                        } else {
                            // Dry oil/acrylic/gouache skims canvas peaks at light pressure, fills valleys when firm.
                            float biteK = clamp(uPaperBite, 0.0, 1.0);
                            float threshold = mix(0.56, 0.04, pressFill);
                            float softness = mix(0.32, 0.09, biteK);
                            float peakMask = smoothstep(threshold - softness, threshold + softness, rawTooth);
                            float dryDepth = uGrainDepth * (1.0 - 0.52 * pressFill);
                            grainMask = clamp(mix(1.0, (0.28 + 0.86 * rawTooth) * mix(1.0, peakMask, biteK), dryDepth), 0.05, 1.0);
                            // World-anchored weave cap prevents overlapping dabs from turning dry-brush into flat plastic.
                            paintSurfaceCap = clamp(mix(1.0, mix(0.45 + 0.72 * rawTooth, peakMask, biteK * 0.65), uGrainDepth * (0.38 + 0.52 * biteK) * (1.0 - 0.48 * pressFill)), 0.06, 1.0);
                        }
                    }

                    // Continuous bristle height & gentle tuft ceiling aligned perpendicular to travel.
                    bool isBristleTip = (uTip == ${BrushTip.BRISTLE.ordinal} || uTip == ${BrushTip.FLAT_BRUSH.ordinal} || uTip == ${BrushTip.ROUND_BRISTLE.ordinal} || uTip == ${BrushTip.FILBERT.ordinal});
                    bool isKnifeTip = (uTip == ${BrushTip.PALETTE_KNIFE.ordinal});
                    if (isBristleTip || isKnifeTip || uImpasto > 0.005) {
                        float axisLen = max(length(uTravelAxis), 0.001);
                        vec2 fwd = uTravelAxis / axisLen;
                        vec2 perp = vec2(-fwd.y, fwd.x);
                        float across = dot(local, perp);
                        float phase = across * 8.5 + sin(uArcLength * 0.011) * 0.25;
                        float r1 = valueNoise(vec2(phase, uArcLength * 0.0032 + 1.3));
                        float r2 = valueNoise(vec2(phase * 2.5 + 4.1, uArcLength * 0.0065 + 9.7));
                        float ridge = clamp(r1 * 0.62 + r2 * 0.38, 0.0, 1.0);
                        if (isKnifeTip) {
                            float rimBevel = smoothstep(0.68, 0.96, dist);
                            paintHeightVal = edge * (0.72 + 0.28 * rimBevel) * (0.86 + 0.14 * ridge);
                            paintSurfaceCap *= mix(1.0, 0.80 + 0.24 * rawTooth, uPaperBite * (1.0 - 0.45 * pressFill));
                        } else if (isBristleTip) {
                            paintHeightVal = edge * (0.24 + 0.76 * ridge) * (0.62 + 0.38 * rawTooth);
                            float dryCombWeight = 1.0 - smoothstep(0.15, 0.55, uWetness);
                            float splitFloor = mix(0.72, 0.36, smoothstep(0.35, 0.95, abs(across)));
                            float combCeil = mix(1.0, mix(splitFloor, 1.0, ridge), 0.42 * dryCombWeight * (1.0 - 0.35 * pressFill));
                            paintSurfaceCap *= combCeil;
                        } else {
                            paintHeightVal = edge * (0.58 + 0.42 * ridge) * (0.72 + 0.28 * rawTooth);
                        }
                    }

                    // ENVELOPE_PAINT_FLOW (2) keeps uColor.a * paintSurfaceCap as the stroke ceiling and accumulates uFlow.
                    if (uMaxEnvelope == 2) {
                        dabAlpha = clamp(edge * grainMask * uFlow, 0.0, 1.0);
                    } else {
                        dabAlpha = clamp(edge * grainMask * uColor.a, 0.0, 1.0);
                    }
                } else {
                    // Pen / Eraser: firm anti-aliased edge
                    dabAlpha = (1.0 - smoothstep(min(uHardness, 1.0 - aa), 1.0 + aa, dist)) * uColor.a;
                }

                dabAlpha *= pigment;
                if (dabAlpha <= 0.001) {
                    discard;
                }
        """.trimIndent()

        // 1. High-fidelity fragment shader with GL_EXT_shader_framebuffer_fetch
        val fragmentShaderCodeFetch = """
            #version 300 es
            #extension GL_EXT_shader_framebuffer_fetch : require
            precision highp float;
            precision highp int;
$commonInputsAndUniforms

            layout(location = 0) inout vec4 fragColor;

$GRAPHITE_HASH_FUNCTIONS_GLSL

            void main() {
$commonDabAlphaEval

                vec4 dst = fragColor;

                // Eraser mode directly attenuates tile
                if (uIsEraser == 1) {
                    fragColor = dst * (1.0 - dabAlpha);
                    return;
                }

                vec3 srcColor = uColor.rgb;

                // Continuous stroke ribbon assembly: max-envelope eliminates overlapping dab coin rings
                if (uMaxEnvelope == 1) {
                    float outEnvelopeA = max(dst.a, dabAlpha);
                    fragColor = vec4(srcColor * outEnvelopeA, outEnvelopeA);
                    return;
                }

                // Paint flow-ceiling accumulation inside cleared stroke buffer:
                // builds coverage smoothly via spacing-compensated flow while preserving
                // world-anchored weave & bristle relief gaps.
                if (uMaxEnvelope == 2) {
                    float cap = uColor.a * paintSurfaceCap;
                    float ceiling = max(dst.a, cap);
                    float nextA = dst.a + dabAlpha * (1.0 - dst.a);
                    float outA = clamp(min(nextA, ceiling), 0.0, 1.0);
                    fragColor = vec4(srcColor * outA, outA);
                    return;
                }

                // Empty tile / front-buffer pixel: direct premultiplied stamp
                if (dst.a <= 0.002) {
                    fragColor = vec4(srcColor * dabAlpha, dabAlpha);
                    return;
                }

                // Check if destination pixel was already painted with the current stroke's color.
                vec3 premulExpected = srcColor * dst.a;
                vec3 colorDiff = abs(dst.rgb - premulExpected);
                bool isSameStrokeColor = all(lessThan(colorDiff, vec3(0.045)));

                float outAlpha = dst.a + dabAlpha * (1.0 - dst.a);

                if (isSameStrokeColor) {
                    fragColor = vec4(srcColor * outAlpha, outAlpha);
                    return;
                }

                // Standard Porter-Duff Over digital art blending
                vec3 outPremul = srcColor * dabAlpha + dst.rgb * (1.0 - dabAlpha);
                fragColor = vec4(clamp(outPremul, 0.0, 1.0), clamp(outAlpha, 0.0, 1.0));
            }
        """.trimIndent()

        // 2. 3-MRT fragment shader for ring-free contiguous passes + true self-overlapping Multiply
        val fragmentShaderCodeMrtFetch = """
            #version 300 es
            #extension GL_EXT_shader_framebuffer_fetch : require
            precision highp float;
            precision highp int;
$commonInputsAndUniforms

            layout(location = 0) inout vec4 c0; // live accumulated stroke premul RGBA
            layout(location = 1) inout vec4 c1; // frozen prior passes premul RGBA
            layout(location = 2) inout vec4 c2; // (passMaxAlpha, arcHi, arcLo, prevRadiusNorm)

$GRAPHITE_HASH_FUNCTIONS_GLSL

            void main() {
$commonDabAlphaEval

                if (uIsEraser == 1) {
                    c0 = c0 * (1.0 - dabAlpha);
                    return;
                }

                bool isFirstPixelTouch = (c2.a <= 0.002);
                float currU16 = mod(floor(uArcLength * 2.0 + 0.5), 65536.0);
                float prevU16 = floor(c2.g * 255.0 + 0.5) * 256.0 + floor(c2.b * 255.0 + 0.5);
                float deltaUnits = mod(currU16 - prevU16 + 65536.0, 65536.0);
                float arcDelta = deltaUnits * 0.5;
                float prevR = max(0.5, c2.a * 516.0 - 4.0);
                float gapThreshold = max(max(prevR, vRadius) * 3.0, 14.0);

                bool isNewPass = !isFirstPixelTouch && (arcDelta > gapThreshold);

                vec4 base = c1;
                float prevPassA = c2.r;
                if (isNewPass) {
                    base = c0;
                    prevPassA = 0.0;
                }
                float newPassA = max(prevPassA, dabAlpha);

                vec3 srcColor = uColor.rgb;
                if (base.a <= 0.002) {
                    c0 = vec4(srcColor * newPassA, newPassA);
                } else {
                    vec3 baseUnpremul = base.rgb / max(base.a, 0.001);
                    vec3 multColor = baseUnpremul * srcColor;
                    vec3 blendedRgb = mix(srcColor, multColor, uMultiply);
                    float outA = base.a + newPassA * (1.0 - base.a);
                    vec3 outPremul = (1.0 - newPassA) * base.rgb
                                   + (1.0 - base.a) * (srcColor * newPassA)
                                   + (base.a * newPassA) * blendedRgb;
                    c0 = vec4(clamp(outPremul, 0.0, 1.0), clamp(outA, 0.0, 1.0));
                }

                c1 = base;
                // Ignore ultra-faint perimeter fringes when advancing prevArc so soft/noisy edges cannot create serrated pass cliffs.
                if (isFirstPixelTouch || isNewPass || dabAlpha >= max(0.01, uColor.a * 0.04)) {
                    float arcHi = floor(currU16 / 256.0) / 255.0;
                    float arcLo = mod(currU16, 256.0) / 255.0;
                    float rNorm = clamp((vRadius + 4.0) / 516.0, 1.0 / 255.0, 1.0);
                    c2 = vec4(newPassA, arcHi, arcLo, rNorm);
                } else {
                    c2 = vec4(newPassA, c2.g, c2.b, c2.a);
                }
            }
        """.trimIndent()

        // 2b. 2-MRT paint fragment shader storing flow-ceiling RGBA (c0) + sculpted impasto height field (c1)
        val fragmentShaderCodePaintMrtFetch = """
            #version 300 es
            #extension GL_EXT_shader_framebuffer_fetch : require
            precision highp float;
            precision highp int;
$commonInputsAndUniforms

            layout(location = 0) inout vec4 c0; // accumulated stroke premul RGBA (RGBA16F)
            layout(location = 1) inout vec4 c1; // (impastoHeight, coverageMask, 0, 1)

$GRAPHITE_HASH_FUNCTIONS_GLSL

            void main() {
$commonDabAlphaEval

                if (uIsEraser == 1) {
                    c0 = c0 * (1.0 - dabAlpha);
                    return;
                }

                vec3 srcColor = uColor.rgb;
                float cap = uColor.a * paintSurfaceCap;
                float ceiling = max(c0.a, cap);
                float nextA = c0.a + dabAlpha * (1.0 - c0.a);
                float outA = clamp(min(nextA, ceiling), 0.0, 1.0);
                c0 = vec4(srcColor * outA, outA);

                float hWeight = clamp(paintEdgeVal * max(0.35, uFlow) * 0.72, 0.0, 1.0);
                float nextH = mix(c1.r, clamp(paintHeightVal * pigment, 0.0, 1.0), hWeight);
                float nextMask = max(c1.g, smoothstep(0.02, 0.28, paintEdgeVal));
                c1 = vec4(clamp(nextH, 0.0, 1.0), clamp(nextMask, 0.0, 1.0), 0.0, 1.0);
            }
        """.trimIndent()

        // 3. Standard fallback fragment shader without framebuffer fetch
        val fragmentShaderCodeFallback = """
            #version 300 es
            precision highp float;
            precision highp int;
$commonInputsAndUniforms

            out vec4 fragColor;

$GRAPHITE_HASH_FUNCTIONS_GLSL

            void main() {
$commonDabAlphaEval

                vec3 srcColor = uColor.rgb;
                float outA = (uMaxEnvelope == 2) ? (dabAlpha * uColor.a) : dabAlpha;
                fragColor = vec4(srcColor * outA, outA);
            }
        """.trimIndent()

        programId = GlUtils.tryCreateProgram(vertexShaderCode, fragmentShaderCodeFetch)
        if (programId != 0) {
            usesFramebufferFetch = true
            Log.i("DabShader", "Initialized with GL_EXT_shader_framebuffer_fetch")
            mrtProgramId = GlUtils.tryCreateProgram(vertexShaderCode, fragmentShaderCodeMrtFetch)
            if (mrtProgramId != 0) {
                usesMrtFetch = true
                mrtHandles = ProgramHandles.fromProgram(mrtProgramId)
                Log.i("DabShader", "Initialized MRT self-multiply shader")
            } else {
                usesMrtFetch = false
                mrtHandles = null
                Log.w("DabShader", "MRT GL_EXT_shader_framebuffer_fetch unavailable; self-overlap multiply uses fallback")
            }
            paintMrtProgramId = GlUtils.tryCreateProgram(vertexShaderCode, fragmentShaderCodePaintMrtFetch)
            if (paintMrtProgramId != 0) {
                usesPaintMrtFetch = true
                paintMrtHandles = ProgramHandles.fromProgram(paintMrtProgramId)
                Log.i("DabShader", "Initialized 2-MRT paint impasto shader")
            } else {
                usesPaintMrtFetch = false
                paintMrtHandles = null
                Log.w("DabShader", "2-MRT paint height shader unavailable; impasto falls back cleanly")
            }
        } else {
            programId = GlUtils.createProgram(vertexShaderCode, fragmentShaderCodeFallback)
            usesFramebufferFetch = false
            usesMrtFetch = false
            usesPaintMrtFetch = false
            mrtProgramId = 0
            paintMrtProgramId = 0
            mrtHandles = null
            paintMrtHandles = null
            Log.i("DabShader", "Initialized with standard fallback shader")
        }
        standardHandles = ProgramHandles.fromProgram(programId)

        val textures = IntArray(1)
        GLES30.glGenTextures(1, textures, 0)
        maskTexture = textures[0]
        val target = GLES30.GL_TEXTURE_2D_ARRAY
        GLES30.glBindTexture(target, maskTexture)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        val masks = TipMasks.layers
        val pixels = ByteBuffer.allocateDirect(masks.size).apply { put(masks); rewind() }
        GLES30.glTexImage3D(
            target, 0, GLES30.GL_RG8, TipMasks.SIZE, TipMasks.SIZE, BrushTip.entries.size,
            0, GLES30.GL_RG, GLES30.GL_UNSIGNED_BYTE, pixels
        )
        GLES30.glBindTexture(target, 0)

        // Setup static Unit Quad in VBO + VAO
        val vaos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        vaoId = vaos[0]
        GLES30.glBindVertexArray(vaoId)

        val vbos = IntArray(1)
        GLES30.glGenBuffers(1, vbos, 0)
        vboId = vbos[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)

        val unitQuad = floatArrayOf(
            -1f, -1f,
             1f, -1f,
             1f,  1f,
            -1f, -1f,
             1f,  1f,
            -1f,  1f
        )
        val buf = ByteBuffer.allocateDirect(unitQuad.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(unitQuad)
        buf.position(0)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, unitQuad.size * 4, buf, GLES30.GL_STATIC_DRAW)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 2 * 4, 0)

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)

        val err = GLES30.glGetError()
        if (err != GLES30.GL_NO_ERROR) {
            Log.e("DabShader", "GL error during DabShader.initGl(): $err")
        }
    }

    fun beginBatch(
        projectionMatrix: FloatArray,
        useMaxEnvelope: Boolean = (wetness > 0.005f || multiply > 0.005f),
        useSelfMultiplyMrt: Boolean = (multiply > 0.005f && usesMrtFetch && wetness <= 0.005f),
        usePaintHeightMrt: Boolean = false,
        aaScale: Float = 1.0f,
        quadPadWorld: Float = 2.0f,
        envelopeMode: Int = if (useMaxEnvelope) ENVELOPE_MAX else ENVELOPE_NORMAL
    ) {
        val handles = when {
            useSelfMultiplyMrt && mrtHandles != null -> mrtHandles
            usePaintHeightMrt && paintMrtHandles != null -> paintMrtHandles
            else -> standardHandles
        }
        activeHandles = handles
        if (handles == null || handles.programId == 0) return

        GLES30.glUseProgram(handles.programId)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D_ARRAY, maskTexture)
        GLES30.glUniform1i(handles.uMasksLoc, 0)
        GLES30.glUniformMatrix4fv(handles.uProjectionLoc, 1, false, projectionMatrix, 0)
        if (handles.uGrainTypeLoc != -1) GLES30.glUniform1i(handles.uGrainTypeLoc, grainType)
        if (handles.uGrainScaleLoc != -1) GLES30.glUniform1f(handles.uGrainScaleLoc, grainScale)
        if (handles.uGrainDepthLoc != -1) GLES30.glUniform1f(handles.uGrainDepthLoc, grainDepth)
        if (handles.uGrainRotationLoc != -1) GLES30.glUniform1f(handles.uGrainRotationLoc, Math.toRadians(grainRotation.toDouble()).toFloat())
        if (handles.uParticleNoiseLoc != -1) GLES30.glUniform1f(handles.uParticleNoiseLoc, particleNoise)
        if (handles.uMinDensityLoc != -1) GLES30.glUniform1f(handles.uMinDensityLoc, minDensity)
        if (handles.uMaxDensityLoc != -1) GLES30.glUniform1f(handles.uMaxDensityLoc, maxDensity)
        if (handles.uWetnessLoc != -1) GLES30.glUniform1f(handles.uWetnessLoc, wetness)
        if (handles.uMultiplyLoc != -1) GLES30.glUniform1f(handles.uMultiplyLoc, multiply)
        if (handles.uPaperBiteLoc != -1) GLES30.glUniform1f(handles.uPaperBiteLoc, paperBite)
        if (handles.uImpastoLoc != -1) GLES30.glUniform1f(handles.uImpastoLoc, impasto)
        if (handles.uMaxEnvelopeLoc != -1) GLES30.glUniform1i(handles.uMaxEnvelopeLoc, envelopeMode)
        if (handles.uAaScaleLoc != -1) GLES30.glUniform1f(handles.uAaScaleLoc, aaScale)
        if (handles.uQuadPadLoc != -1) GLES30.glUniform1f(handles.uQuadPadLoc, quadPadWorld)
        GLES30.glBindVertexArray(vaoId)
        hasCachedUniforms = false
    }

    fun renderDabFast(
        centerX: Float,
        centerY: Float,
        radius: Float,
        colorRgb: Int,
        alpha: Float,
        hardness: Float,
        brushMode: Int = 0,
        pressure: Float = 0.5f,
        worldOffsetX: Float = 0f,
        worldOffsetY: Float = 0f,
        isEraser: Boolean = false,
        flow: Float = 1.0f,
        arcLength: Float = 0.0f,
        skipFactor: Float = 0.0f,
        poolFactor: Float = 0.0f,
        dirX: Float = 1.0f,
        dirY: Float = 0.0f
    ) {
        val handles = activeHandles ?: return
        if (handles.programId == 0) return

        GLES30.glUniform2f(handles.uCenterLoc, centerX, centerY)
        GLES30.glUniform1f(handles.uRadiusLoc, radius)

        if (!hasCachedUniforms || worldOffsetX != cachedWorldOffsetX || worldOffsetY != cachedWorldOffsetY) {
            cachedWorldOffsetX = worldOffsetX
            cachedWorldOffsetY = worldOffsetY
            GLES30.glUniform2f(handles.uWorldOffsetLoc, worldOffsetX, worldOffsetY)
        }

        if (!hasCachedUniforms || colorRgb != cachedColorRgb || alpha != cachedAlpha) {
            cachedColorRgb = colorRgb
            cachedAlpha = alpha
            val red = ((colorRgb shr 16) and 0xFF) / 255.0f
            val green = ((colorRgb shr 8) and 0xFF) / 255.0f
            val blue = (colorRgb and 0xFF) / 255.0f
            GLES30.glUniform4f(handles.uColorLoc, red, green, blue, alpha)
        }

        val clampedHardness = hardness.coerceIn(0.01f, 0.99f)
        if (!hasCachedUniforms || clampedHardness != cachedHardness) {
            cachedHardness = clampedHardness
            GLES30.glUniform1f(handles.uHardnessLoc, clampedHardness)
        }

        val changed = brushMode xor cachedBrushMode
        if (!hasCachedUniforms || (changed and 0xffff) != 0) {
            GLES30.glUniform1i(handles.uBrushModeLoc, brushMode and 0xff)
            GLES30.glUniform1i(handles.uTipLoc, BrushTip.fromMode(brushMode).ordinal)
        }
        if (!hasCachedUniforms || (changed ushr 16) != 0) {
            val angle = Math.toRadians(TipRotation.fromMode(brushMode).toDouble())
            GLES30.glUniform2f(handles.uTipAxisLoc, Math.cos(angle).toFloat(), Math.sin(angle).toFloat())
        }
        cachedBrushMode = brushMode

        val clampedPressure = pressure.coerceIn(0.01f, 1.0f)
        if (!hasCachedUniforms || clampedPressure != cachedPressure) {
            cachedPressure = clampedPressure
            GLES30.glUniform1f(handles.uPressureLoc, clampedPressure)
        }

        if (handles.uFlowLoc != -1) {
            val clampedFlow = flow.coerceIn(0.0f, 1.0f)
            if (!hasCachedUniforms || clampedFlow != cachedFlow) {
                cachedFlow = clampedFlow
                GLES30.glUniform1f(handles.uFlowLoc, clampedFlow)
            }
        }
        if (handles.uArcLengthLoc != -1) {
            if (!hasCachedUniforms || arcLength != cachedArcLength) {
                cachedArcLength = arcLength
                GLES30.glUniform1f(handles.uArcLengthLoc, arcLength)
            }
        }
        val eraserInt = if (isEraser) 1 else 0
        if (handles.uIsEraserLoc != -1 && (!hasCachedUniforms || eraserInt != cachedIsEraser)) {
            cachedIsEraser = eraserInt
            GLES30.glUniform1i(handles.uIsEraserLoc, eraserInt)
        }
        if (handles.uSkipFactorLoc != -1) {
            val clampedSkip = skipFactor.coerceIn(0.0f, 1.0f)
            if (!hasCachedUniforms || clampedSkip != cachedSkipFactor) {
                cachedSkipFactor = clampedSkip
                GLES30.glUniform1f(handles.uSkipFactorLoc, clampedSkip)
            }
        }
        if (handles.uPoolFactorLoc != -1) {
            val clampedPool = poolFactor.coerceIn(0.0f, 1.0f)
            if (!hasCachedUniforms || clampedPool != cachedPoolFactor) {
                cachedPoolFactor = clampedPool
                GLES30.glUniform1f(handles.uPoolFactorLoc, clampedPool)
            }
        }
        if (handles.uTravelAxisLoc != -1 && (!hasCachedUniforms || dirX != cachedDirX || dirY != cachedDirY)) {
            cachedDirX = dirX
            cachedDirY = dirY
            GLES30.glUniform2f(handles.uTravelAxisLoc, dirX, dirY)
        }
        hasCachedUniforms = true

        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
    }

    fun endBatch() {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D_ARRAY, 0)
        GLES30.glBindVertexArray(0)
        activeHandles = null
        hasCachedUniforms = false
    }

    fun renderDab(
        centerX: Float,
        centerY: Float,
        radius: Float,
        colorRgb: Int,
        alpha: Float,
        hardness: Float,
        brushMode: Int = 0,
        pressure: Float = 0.5f,
        worldOffsetX: Float = 0f,
        worldOffsetY: Float = 0f,
        projectionMatrix: FloatArray,
        isEraser: Boolean = false
    ) {
        if (programId == 0) return

        beginBatch(projectionMatrix)
        renderDabFast(
            centerX = centerX,
            centerY = centerY,
            radius = radius,
            colorRgb = colorRgb,
            alpha = alpha,
            hardness = hardness,
            brushMode = brushMode,
            pressure = pressure,
            worldOffsetX = worldOffsetX,
            worldOffsetY = worldOffsetY,
            isEraser = isEraser
        )
        endBatch()
    }

    fun releaseGl() {
        if (maskTexture != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(maskTexture), 0)
            maskTexture = 0
        }
        if (vaoId != 0) {
            GLES30.glDeleteVertexArrays(1, intArrayOf(vaoId), 0)
            vaoId = 0
        }
        if (vboId != 0) {
            GLES30.glDeleteBuffers(1, intArrayOf(vboId), 0)
            vboId = 0
        }
        if (programId != 0) {
            GLES30.glDeleteProgram(programId)
            programId = 0
        }
        if (mrtProgramId != 0) {
            GLES30.glDeleteProgram(mrtProgramId)
            mrtProgramId = 0
        }
        if (paintMrtProgramId != 0) {
            GLES30.glDeleteProgram(paintMrtProgramId)
            paintMrtProgramId = 0
        }
        standardHandles = null
        mrtHandles = null
        paintMrtHandles = null
        activeHandles = null
    }

    companion object {
        const val ENVELOPE_NORMAL = 0
        const val ENVELOPE_MAX = 1
        const val ENVELOPE_PAINT_FLOW = 2

        private const val GRAPHITE_HASH_FUNCTIONS_GLSL = """
            // 2D pseudo-random hash generator
            float hash12(vec2 p) {
                vec3 p3 = fract(vec3(p.xyx) * 0.1031);
                p3 += dot(p3, p3.yzx + 33.33);
                return fract((p3.x + p3.y) * p3.z);
            }

            // Smooth 2D value noise with cubic Hermite interpolation
            float valueNoise(vec2 p) {
                vec2 i = floor(p);
                vec2 f = fract(p);
                vec2 u = f * f * (3.0 - 2.0 * f);
                float a = hash12(i);
                float b = hash12(i + vec2(1.0, 0.0));
                float c = hash12(i + vec2(0.0, 1.0));
                float d = hash12(i + vec2(1.0, 1.0));
                return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
            }

            // Multi-octave procedural paper tooth evaluation (world-space stationary coordinates)
            // 0: Smooth, 1: Medium, 2: Rough, 3: Canvas, 4: Laid, 5: Crosshatch,
            // 6: Halftone, 7: Stipple, 8: Woodgrain, 9: Linen, 10: Watercolor, 11: Honeycomb
            float evaluatePaperGrain(vec2 worldPos, int grainType, float grainScale, float grainRotationRad) {
                float cr = cos(grainRotationRad);
                float sr = sin(grainRotationRad);
                vec2 rotPos = vec2(worldPos.x * cr + worldPos.y * sr, -worldPos.x * sr + worldPos.y * cr);
                vec2 p = rotPos / max(grainScale * 3.5, 0.5);

                if (grainType == 0) {
                    // 0. Smooth (Hot Press): delicate high-frequency micro-grain
                    float n1 = valueNoise(p * 2.2);
                    float n2 = valueNoise(p * 4.5);
                    return clamp(n1 * 0.65 + n2 * 0.35, 0.0, 1.0);
                } else if (grainType == 1) {
                    // 1. Medium (Cold Press): classic natural paper tooth
                    float n1 = valueNoise(p * 0.7);
                    float n2 = valueNoise(p * 1.5);
                    float n3 = valueNoise(p * 3.2);
                    return clamp(n1 * 0.50 + n2 * 0.35 + n3 * 0.15, 0.0, 1.0);
                } else if (grainType == 2) {
                    // 2. Rough (Charcoal / Torchon): granulating ridges and deep hollow pockets
                    float n1 = valueNoise(p * 0.4);
                    float n2 = valueNoise(p * 0.9);
                    float n3 = valueNoise(p * 2.0);
                    float base = n1 * 0.55 + n2 * 0.35 + n3 * 0.10;
                    return smoothstep(0.20, 0.80, base);
                } else if (grainType == 3) {
                    // 3. Canvas (Linen Weave): orthogonal woven warp-and-weft fabric
                    vec2 cp = p * 0.45;
                    cp += vec2(valueNoise(cp * 0.4), valueNoise(cp * 0.4 + vec2(12.3, 45.6))) * 0.25;
                    float warp = sin(cp.x * 6.283185);
                    float weft = sin(cp.y * 6.283185);
                    float weave = (warp * sin(cp.y * 3.141592) + weft * cos(cp.x * 3.141592)) * 0.5 + 0.5;
                    float micro = valueNoise(p * 1.6) * 0.20;
                    return clamp(weave * 0.80 + micro, 0.0, 1.0);
                } else if (grainType == 4) {
                    // 4. Laid (Ribbed Wire): antique wire laid lines and vertical chain marks
                    vec2 lp = p * 0.45;
                    lp.x += valueNoise(lp * 0.3) * 0.18;
                    float laid = sin(lp.y * 4.712389) * 0.5 + 0.5;
                    float chain = smoothstep(0.85, 1.0, cos(lp.x * 0.628318) * 0.5 + 0.5);
                    float pulp = valueNoise(p * 1.0) * 0.25;
                    return clamp(laid * 0.60 + chain * 0.25 + pulp, 0.0, 1.0);
                } else if (grainType == 5) {
                    // 5. Crosshatch: crisp diagonal engraved pencil/ink hatching strokes
                    float jitter = (valueNoise(p * 0.45) - 0.5) * 0.40;
                    float d1 = abs(fract((p.x + p.y) * 0.26 + jitter) - 0.5) * 2.0;
                    float d2 = abs(fract((p.x - p.y) * 0.26 - jitter) - 0.5) * 2.0;
                    float line1 = smoothstep(0.28, 0.82, d1);
                    float line2 = smoothstep(0.32, 0.86, d2);
                    return clamp(min(line1, mix(1.0, line2, 0.72)), 0.0, 1.0);
                } else if (grainType == 6) {
                    // 6. Halftone: staggered Ben-Day circular screen dots
                    vec2 hp = p * 0.32;
                    float row = floor(hp.y);
                    hp.x += mod(row, 2.0) * 0.5;
                    vec2 cell = fract(hp) - 0.5;
                    float distDot = length(cell);
                    return smoothstep(0.46, 0.16, distDot);
                } else if (grainType == 7) {
                    // 7. Stipple: organic mineral speckle & crisp charcoal sand pockets
                    float s1 = hash12(floor(p * 2.6));
                    float s2 = valueNoise(p * 1.4);
                    float sp = smoothstep(0.35, 0.85, s1);
                    return clamp(sp * 0.62 + s2 * 0.38, 0.0, 1.0);
                } else if (grainType == 8) {
                    // 8. Woodgrain: warped flowing organic rings and timber fiber grooves
                    float n = valueNoise(vec2(p.x * 0.18, p.y * 0.65));
                    float ring = sin((p.y * 0.55 + n * 4.8) * 3.141592) * 0.5 + 0.5;
                    float fineFiber = valueNoise(vec2(p.x * 0.5, p.y * 3.2)) * 0.24;
                    return clamp(smoothstep(0.15, 0.85, ring) * 0.78 + fineFiber, 0.0, 1.0);
                } else if (grainType == 9) {
                    // 9. Linen Twill: fine diagonal herringbone/twill fabric ridges
                    vec2 tp = p * 0.65;
                    float diag = abs(fract(tp.x * 0.45 + floor(tp.y * 2.0) * 0.22) - 0.5) * 2.0;
                    float thread = smoothstep(0.15, 0.85, sin(tp.y * 6.283185) * 0.5 + 0.5);
                    float micro = valueNoise(p * 1.8) * 0.18;
                    return clamp((diag * 0.55 + thread * 0.45) * 0.85 + micro, 0.0, 1.0);
                } else if (grainType == 10) {
                    // 10. Watercolor Cotton: billowy soft cellulose blooms & fibrous valleys
                    float low = valueNoise(p * 0.32);
                    vec2 warp = p + vec2(low, valueNoise(p * 0.32 + vec2(7.1, 13.7))) * 1.6;
                    float f1 = valueNoise(warp * 0.9);
                    float f2 = valueNoise(warp * 2.1);
                    return smoothstep(0.18, 0.84, low * 0.40 + f1 * 0.42 + f2 * 0.18);
                } else if (grainType == 11) {
                    // 11. Honeycomb: tessellated hexagonal stone/cell grain
                    vec2 r = vec2(1.0, 1.7320508);
                    vec2 h = r * 0.5;
                    vec2 gp = p * 0.36;
                    vec2 a = mod(gp, r) - h;
                    vec2 b = mod(gp - h, r) - h;
                    vec2 gv = dot(a, a) < dot(b, b) ? a : b;
                    float edgeDist = 0.5 - max(abs(gv.x), dot(abs(gv), normalize(r)));
                    float cellShade = smoothstep(0.02, 0.24, edgeDist);
                    float tooth = valueNoise(p * 1.3) * 0.20;
                    return clamp(cellShade * 0.82 + tooth, 0.0, 1.0);
                }

                // Default Cold Press fallback
                return valueNoise(p);
            }

            // High-frequency stochastic micro-particle deposition hash per dab stamp
            float particleHash(vec2 p, vec2 dabCenter) {
                ivec2 ip = ivec2(floor(p));
                ivec2 ic = ivec2(floor(dabCenter * 8.0));
                uint h = (uint(ip.x) * 1664525u + uint(ip.y) * 1013904223u + uint(ic.x) * 374761393u + uint(ic.y) * 668265263u) ^ 0x6a09e667u;
                h = (h ^ (h >> 13u)) * 2246822519u;
                return float((h ^ (h >> 16u)) & 0xffffu) / 65535.0;
            }
        """

        private val GRAPHITE_PHYSICS_GLSL = """
                    // 1. Multi-octave procedural paper tooth (fixed to world coordinates)
                    float rawTooth = evaluatePaperGrain(vWorldPos, uGrainType, uGrainScale, uGrainRotation);
                    float pRand = particleHash(pixelCoord, vDabCenter);

                    // 2. Lead / ink contact edge falloff + strictly inward capillary feathering when wet
                    float wetBleed = rawTooth * 0.16 * uWetness * (0.40 + 0.60 * uGrainDepth);
                    float effectiveDist = mix(dist, dist + wetBleed, smoothstep(0.50, 0.95, dist));
                    float wetHardness = mix(uHardness, min(uHardness, 0.70), uWetness * 0.50);
                    float leadEdge = 1.0 - smoothstep(min(wetHardness, 1.0 - aa), 1.0 + aa, effectiveDist);

                    // 3. Dry graphite & ballpoint ink catch paper peaks; wet ink pools into paper valleys.
                    // uPaperBite sharpens the peak threshold at light pressure and crushes valleys shut when firm.
                    float pressureNorm = clamp(uPressure, 0.0, 1.0);
                    float effectiveTooth = mix(rawTooth, 1.0 - rawTooth * 0.85, uWetness);
                    float toothMod = (effectiveTooth - 0.5) * 2.0;
                    float dryContrast = mix(0.65, 0.20, pressureNorm);
                    float wetContrast = mix(0.32, 0.14, pressureNorm);
                    float contrast = mix(dryContrast, wetContrast, uWetness) * uGrainDepth;
                    float dryToothCenter = mix(0.72, 0.96, pressureNorm * pressureNorm);
                    float toothCenter = mix(1.0, mix(dryToothCenter, 0.92, uWetness), uGrainDepth);
                    float toothCoverage = clamp(toothCenter + toothMod * contrast, 0.0, 1.0);

                    float biteK = clamp(uPaperBite, 0.0, 1.0);
                    float biteThreshold = mix(0.54, 0.02, smoothstep(0.05, 0.82, pressureNorm));
                    float biteSoft = mix(0.28, 0.08, biteK);
                    float biteMask = smoothstep(biteThreshold - biteSoft, biteThreshold + biteSoft, effectiveTooth);
                    toothCoverage *= mix(1.0, biteMask, uGrainDepth * biteK);

                    // Pooling fills paper valleys with viscous ink/pigment and suppresses skipping
                    float poolF = clamp(uPoolFactor, 0.0, 1.0);
                    toothCoverage = mix(toothCoverage, 1.0, poolF * 0.85);

                    // 4. Dry particle stipple dissolves smoothly into liquid wash as wetness rises
                    float effectiveNoise = uParticleNoise * (1.0 - uWetness * 0.80);
                    // Paper pores stay fixed between overlapping dabs. Light strokes skip
                    // more valleys, while a firm stroke presses pigment into them.
                    float pore = particleHash(pixelCoord, vec2(0.0));
                    float skip = (1.0 - smoothstep(0.15, 0.6, pore + toothMod * 0.35))
                               * uGrainDepth * effectiveNoise * (1.0 - 0.75 * pressureNorm) * (1.0 - poolF * 0.90);
                    float microGrain = mix(1.0, 0.76 + 0.48 * pRand, effectiveNoise) * (1.0 - skip);

                    // 5. Kinematic starvation: railroading on ball/round tips, dry-brush streaks on fibrous nibs
                    float skipF = clamp(uSkipFactor, 0.0, 1.0) * (1.0 - poolF * 0.92);
                    float starveMask = 1.0;
                    if (skipF > 0.01) {
                        float axisLen = max(length(uTravelAxis), 0.001);
                        vec2 fwd = uTravelAxis / axisLen;
                        vec2 perpAxis = vec2(-fwd.y, fwd.x);
                        float perpDist = abs(dot(local, perpAxis));
                        if (uTip == 0 || uTip == ${BrushTip.BALLPOINT.ordinal}) {
                            float centerGap = 1.0 - smoothstep(0.10, 0.54, perpDist);
                            float trackBreak = smoothstep(0.20, 0.78, (1.0 - rawTooth) * 0.65 + (1.0 - pore) * 0.35);
                            starveMask = 1.0 - clamp(skipF * centerGap * (0.58 + 0.42 * trackBreak), 0.0, 0.92);
                        } else {
                            // Organic anisotropic dry-brush breakup tied to world paper tooth (no sine rake stripes).
                            float across = dot(local, perpAxis) * 2.2;
                            float along = dot(vWorldPos, fwd) * 0.035;
                            float sideWorld = dot(vWorldPos, perpAxis) * 0.14;
                            float n1 = valueNoise(vec2(across + sideWorld, along));
                            float n2 = valueNoise(vec2(across * 2.3 - sideWorld * 0.6, along * 2.1 + 7.3));
                            float fiber = n1 * 0.62 + n2 * 0.38;
                            float dryBreak = smoothstep(0.28, 0.88, fiber * 0.48 + (1.0 - rawTooth) * 0.38 + (1.0 - pore) * 0.14);
                            starveMask = 1.0 - clamp(skipF * dryBreak * 0.68, 0.0, 0.78);
                        }
                    }

                    // 6. Continuous deposition + subtle pooled meniscus ring
                    float meniscus = 1.0 + 0.24 * poolF * smoothstep(0.45, 0.88, dist) * (1.0 - smoothstep(0.88, 1.02, dist));
                    float density = uFlow;
                    dabAlpha = clamp(leadEdge * toothCoverage * microGrain * starveMask * meniscus * density * uColor.a, 0.0, 1.0);
        """
    }
}

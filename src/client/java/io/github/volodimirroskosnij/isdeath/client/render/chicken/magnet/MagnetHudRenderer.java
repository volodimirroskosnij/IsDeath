package io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenMath;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetPole;
import io.github.volodimirroskosnij.isdeath.network.IsDeathNetworking;
import java.util.Arrays;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Renders the bottom-right HUD 3D voxel arrow beside the hotbar whenever the local player is wearing
 * a tamed {@code magnet} Chicken on their head:
 * <ul>
 *   <li>Same dimension: clean 3D arrow (no world icon) pointing directly toward the paired twin + distance;</li>
 *   <li>Different dimension with an active portal in range: crisp miniature target-world icon
 *       (Overworld / Nether / End) + 3D arrow pointing toward the nearest matching portal + distance;</li>
 *   <li>Different dimension with no portal in range: miniature target-world icon + static 3D arrow.</li>
 * </ul>
 */
public final class MagnetHudRenderer {

    private static final int ARROW_BOX_COUNT = 5;
    private static final int MAX_FACES = ARROW_BOX_COUNT * 6;

    /** Voxel cuboids forming the 3D arrow pointing along +Z (x0, y0, z0, sx, sy, sz, roleId). */
    private static final float[][] ARROW_BOXES = {
            {-0.18f, -0.18f, -0.82f, 0.36f, 0.36f, 0.92f, 0}, // shaft (pole main)
            {-0.23f, -0.23f, -0.98f, 0.46f, 0.46f, 0.18f, 2}, // rear metallic silver cap
            {-0.48f, -0.20f, 0.08f, 0.96f, 0.40f, 0.28f, 0},  // arrowhead wide base
            {-0.33f, -0.17f, 0.34f, 0.66f, 0.34f, 0.26f, 1},  // arrowhead mid taper (pole dark)
            {-0.18f, -0.14f, 0.58f, 0.36f, 0.28f, 0.22f, 2}   // silver metallic spear tip
    };

    private static final int[][] FACE_VERTS = {
            {0, 1, 2, 3}, {4, 7, 6, 5}, {0, 4, 5, 1},
            {2, 6, 7, 3}, {0, 3, 7, 4}, {1, 5, 6, 2}
    };

    private static final float[][] FACE_NORMALS = {
            {0, -1, 0}, {0, 1, 0}, {0, 0, -1},
            {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}
    };

    private static final float LIGHT_X = 0.40f;
    private static final float LIGHT_Y = 0.80f;
    private static final float LIGHT_Z = -0.45f;

    /** Pre-allocated scratch buffers so HUD rendering performs zero per-frame allocations. */
    private static final float[][] VERTS_SCRATCH = new float[8][3];
    private static final RenderFace[] FACES_SCRATCH = new RenderFace[MAX_FACES];
    private static final RenderFace[] SORT_SCRATCH = new RenderFace[MAX_FACES];

    static {
        for (int i = 0; i < MAX_FACES; i++) {
            FACES_SCRATCH[i] = new RenderFace();
        }
    }

    private static final class RenderFace {
        float depth;
        final float[] xs = new float[4];
        final float[] ys = new float[4];
        int r;
        int g;
        int b;
    }

    private MagnetHudRenderer() {
    }

    public static void render(GuiGraphics graphics, float partialTick) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.options.hideGui || client.screen != null) {
            return;
        }
        IsDeathNetworking.MagnetHudSyncPayload hud = MagnetClientState.getCurrentHud();
        if (!hud.active()) {
            return;
        }

        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();
        // Position cleanly to the right of the 182px hotbar in the bottom-right corner
        int centerX = Math.min(screenW - 24, screenW / 2 + 122);
        int centerY = screenH - 26;

        boolean red = hud.myPole() == MagnetPole.RED;
        int textColor = red ? 0xFFFFD2D2 : 0xFFC8E4FF;

        if (hud.sameDimension()) {
            // Both chickens in the same world: clean 3D arrow only (no world icon!)
            Camera camera = client.gameRenderer.getMainCamera();
            Vec3 eye = camera.getPosition();
            MagnetChickenMath.ArrowDirection3D dir = MagnetChickenMath.computeArrowDirection3D(
                    eye.x, eye.y, eye.z,
                    camera.getYRot(), camera.getXRot(),
                    hud.targetX(), hud.targetY(), hud.targetZ()
            );

            render3dVoxelArrow(
                    graphics.pose(),
                    centerX,
                    centerY - 4,
                    15.5f,
                    dir.relYawDeg(),
                    dir.relPitchDeg(),
                    red
            );

            long meters = Math.max(0L, Math.round(dir.distance()));
            graphics.drawCenteredString(client.font, meters + " м", centerX, centerY + 11, textColor);
        } else if (hud.hasTargetPos()) {
            // Partner is in another world & portal found: miniature world icon + 3D arrow pointing to portal
            Camera camera = client.gameRenderer.getMainCamera();
            Vec3 eye = camera.getPosition();
            MagnetChickenMath.ArrowDirection3D dir = MagnetChickenMath.computeArrowDirection3D(
                    eye.x, eye.y, eye.z,
                    camera.getYRot(), camera.getXRot(),
                    hud.targetX(), hud.targetY(), hud.targetZ()
            );

            renderMiniWorldIcon(graphics, centerX - 22, centerY - 11, hud.targetDimensionKind());
            render3dVoxelArrow(
                    graphics.pose(),
                    centerX + 9,
                    centerY - 4,
                    12.5f,
                    dir.relYawDeg(),
                    dir.relPitchDeg(),
                    red
            );

            long meters = Math.max(0L, Math.round(dir.distance()));
            graphics.drawCenteredString(client.font, meters + " м", centerX + 9, centerY + 11, textColor);
        } else {
            // Partner is in another world & no portal nearby: miniature world icon + static frozen arrow
            renderMiniWorldIcon(graphics, centerX - 22, centerY - 11, hud.targetDimensionKind());
            render3dVoxelArrow(
                    graphics.pose(),
                    centerX + 9,
                    centerY - 2,
                    12.5f,
                    MagnetChickenMath.STATIC_PORTAL_ARROW_YAW_DEG,
                    MagnetChickenMath.STATIC_PORTAL_ARROW_PITCH_DEG,
                    red
            );
        }
    }

    private static void renderMiniWorldIcon(GuiGraphics graphics, int x, int y, byte dimKind) {
        int u = switch (dimKind) {
            case MagnetChickenMath.DIM_NETHER -> 16;
            case MagnetChickenMath.DIM_END -> 32;
            default -> 0;
        };
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.blit(MagnetChickenRendererSupport.WORLDS_TEXTURE, x, y, 16, 16, u, 0, 16, 16, 48, 16);
        RenderSystem.disableBlend();
    }

    /**
     * Software-projects and draws the 3D shaded voxel arrow using Blaze3D {@code POSITION_COLOR}
     * quads with painter's-algorithm depth sorting (zero custom shaders, 100% Sodium/macOS safe).
     */
    private static void render3dVoxelArrow(
            PoseStack poseStack,
            float centerX,
            float centerY,
            float pixelScale,
            float relYawDeg,
            float relPitchDeg,
            boolean red
    ) {
        // Transform arrow (+Z = forward, +X = right, +Y = up) into screen-space view coordinates:
        // First tilt arrow pitch around X, then rotate by relYaw around Y, plus subtle 18 deg elevation look
        double yawRad = Math.toRadians(relYawDeg);
        double pitchRad = Math.toRadians(-relPitchDeg);
        double tiltViewRad = Math.toRadians(-20.0);

        float cy = (float) Math.cos(yawRad);
        float sy = (float) Math.sin(yawRad);
        float cp = (float) Math.cos(pitchRad);
        float sp = (float) Math.sin(pitchRad);
        float ct = (float) Math.cos(tiltViewRad);
        float st = (float) Math.sin(tiltViewRad);

        int mainHex = red ? 0xEB3434 : 0x2C78F2;
        int darkHex = red ? 0x9C1A1A : 0x1848A8;
        int silverHex = 0xDCE5F0;

        int faceCount = 0;
        for (int bi = 0; bi < ARROW_BOX_COUNT; bi++) {
            float[] bx = ARROW_BOXES[bi];
            float x0 = bx[0];
            float y0 = bx[1];
            float z0 = bx[2];
            float x1 = x0 + bx[3];
            float y1 = y0 + bx[4];
            float z1 = z0 + bx[5];
            int role = (int) bx[6];
            int hex = role == 2 ? silverHex : (role == 1 ? darkHex : mainHex);
            int baseR = (hex >> 16) & 0xFF;
            int baseG = (hex >> 8) & 0xFF;
            int baseB = hex & 0xFF;

            setVert(0, x0, y0, z0, cp, sp, cy, sy, ct, st);
            setVert(1, x1, y0, z0, cp, sp, cy, sy, ct, st);
            setVert(2, x1, y0, z1, cp, sp, cy, sy, ct, st);
            setVert(3, x0, y0, z1, cp, sp, cy, sy, ct, st);
            setVert(4, x0, y1, z0, cp, sp, cy, sy, ct, st);
            setVert(5, x1, y1, z0, cp, sp, cy, sy, ct, st);
            setVert(6, x1, y1, z1, cp, sp, cy, sy, ct, st);
            setVert(7, x0, y1, z1, cp, sp, cy, sy, ct, st);

            for (int f = 0; f < 6; f++) {
                int[] idx = FACE_VERTS[f];
                float[] p0 = VERTS_SCRATCH[idx[0]];
                float[] p1 = VERTS_SCRATCH[idx[1]];
                float[] p2 = VERTS_SCRATCH[idx[2]];
                float[] p3 = VERTS_SCRATCH[idx[3]];

                float ux = p1[0] - p0[0];
                float uy = p1[1] - p0[1];
                float vx = p2[0] - p0[0];
                float vy = p2[1] - p0[1];
                // Camera looks along +Z from -3.4, so front-facing outward normals have negative Z cross product
                if (ux * vy - uy * vx >= 0.0f) {
                    continue;
                }

                float[] n = FACE_NORMALS[f];
                // Rotate normal identically for accurate 3D specular/diffuse shading
                float ny1 = n[1] * cp - n[2] * sp;
                float nz1 = n[1] * sp + n[2] * cp;
                float nx2 = n[0] * cy + nz1 * sy;
                float nz2 = -n[0] * sy + nz1 * cy;
                float ny3 = ny1 * ct - nz2 * st;
                float nz3 = ny1 * st + nz2 * ct;

                float ndotl = Math.max(0.0f, nx2 * LIGHT_X + ny3 * LIGHT_Y + nz3 * LIGHT_Z);
                float shade = 0.52f + 0.48f * ndotl;

                RenderFace rf = FACES_SCRATCH[faceCount];
                rf.depth = (p0[2] + p1[2] + p2[2] + p3[2]) * 0.25f;
                rf.r = Mth.clamp(Math.round(baseR * shade), 0, 255);
                rf.g = Mth.clamp(Math.round(baseG * shade), 0, 255);
                rf.b = Mth.clamp(Math.round(baseB * shade), 0, 255);

                // Subtle perspective projection so closer tip looks larger than tail!
                projectVertex(p0, centerX, centerY, pixelScale, rf, 0);
                projectVertex(p1, centerX, centerY, pixelScale, rf, 1);
                projectVertex(p2, centerX, centerY, pixelScale, rf, 2);
                projectVertex(p3, centerX, centerY, pixelScale, rf, 3);
                SORT_SCRATCH[faceCount] = rf;
                faceCount++;
            }
        }

        if (faceCount == 0) {
            return;
        }
        Arrays.sort(SORT_SCRATCH, 0, faceCount, (a, b) -> Float.compare(b.depth, a.depth));

        Matrix4f mat = poseStack.last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < faceCount; i++) {
            RenderFace rf = SORT_SCRATCH[i];
            for (int k = 0; k < 4; k++) {
                buf.vertex(mat, rf.xs[k], rf.ys[k], 0.0f).color(rf.r, rf.g, rf.b, 255).endVertex();
            }
        }
        Tesselator.getInstance().end();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void setVert(
            int idx,
            float x,
            float y,
            float z,
            float cp,
            float sp,
            float cy,
            float sy,
            float ct,
            float st
    ) {
        // 1. Pitch around X
        float y1 = y * cp - z * sp;
        float z1 = y * sp + z * cp;
        // 2. Yaw around Y (+90 deg maps +Z forward arrow to +X right on screen!)
        float x2 = x * cy + z1 * sy;
        float z2 = -x * sy + z1 * cy;
        // 3. Slight downward camera tilt so a flat horizontal arrow shows rich 3D top depth
        float y3 = y1 * ct - z2 * st;
        float z3 = y1 * st + z2 * ct;
        VERTS_SCRATCH[idx][0] = x2;
        VERTS_SCRATCH[idx][1] = y3;
        VERTS_SCRATCH[idx][2] = z3;
    }

    private static void projectVertex(
            float[] p,
            float centerX,
            float centerY,
            float pixelScale,
            RenderFace out,
            int corner
    ) {
        float persp = 3.4f / (3.4f + p[2]);
        out.xs[corner] = centerX + p[0] * pixelScale * persp;
        out.ys[corner] = centerY - p[1] * pixelScale * persp;
    }
}

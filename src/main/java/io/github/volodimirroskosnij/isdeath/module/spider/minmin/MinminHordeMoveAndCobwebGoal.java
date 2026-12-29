package io.github.volodimirroskosnij.isdeath.module.spider.minmin;

import java.util.EnumSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Cohesive horde locomotion and 10-block cobweb-nest tether goal for {@link MinminSpiderModule}:
 * <ul>
 *   <li>Binds the horde to the nearest existing dry {@code minecraft:cobweb} within 24 blocks as its
 *       nest (from which lost members hatch automatically every 4 seconds without requiring existing
 *       spiders to climb onto or pile up on ceiling cobwebs).</li>
 *   <li>Strictly keeps every spider within {@value MinminSpiderMath#NEST_TETHER_RADIUS} blocks of its
 *       bound nest cobweb; spiders that drift near or past the 10-block boundary immediately return.</li>
 *   <li>When no cobweb exists within 24 blocks (nomadic horde), patrols freely around its leader
 *       while strictly avoiding water and lava.</li>
 * </ul>
 */
final class MinminHordeMoveAndCobwebGoal extends Goal {

    private static final int REPATH_INTERVAL_TICKS = 14;
    private static final int DIRECT_DECISION_INTERVAL_TICKS = 8;
    private static final double DIRECT_FOLLOW_MAX_DIST_SQR = 64.0;
    private static final double DIRECT_RETURN_MAX_DIST_SQR = 576.0;

    private final CaveSpider spider;
    private boolean directSteerActive;
    private double directTargetX;
    private double directTargetY;
    private double directTargetZ;
    private double directSpeed;

    MinminHordeMoveAndCobwebGoal(CaveSpider spider) {
        this.spider = spider;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return this.spider.getTarget() == null && this.spider.level() instanceof ServerLevel;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void stop() {
        this.directSteerActive = false;
        MinminRuntimeState runtime = MinminSpiderController.getOrCreateState(this.spider);
        runtime.calmNestCrawling = false;
        runtime.clearDesiredMove();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(this.spider.level() instanceof ServerLevel level)) {
            return;
        }
        MinminRuntimeState runtime = MinminSpiderController.getOrCreateState(this.spider);
        UUID hordeId = runtime.hordeId != null ? runtime.hordeId : MinminSpiderController.getHordeId(this.spider);
        if (hordeId == null) {
            return;
        }

        long gameTime = level.getGameTime();
        // Fast path: when calmly crawling inside our cobweb nest, periodically pick a new 3D point inside the web
        if (runtime.calmNestCrawling) {
            if (!MinminSpiderController.isInsideCobweb(level, this.spider, runtime.scratchPos)) {
                runtime.calmNestCrawling = false;
            } else {
                MinminHordeManager.HordeRecord horde = MinminHordeManager.getAndRefreshHorde(level, runtime, gameTime);
                BlockPos nest = horde != null ? horde.nestPos : null;
                if (nest != null && level.isLoaded(nest) && level.getBlockState(nest).is(Blocks.COBWEB)) {
                    if (this.spider.tickCount >= runtime.nextWebWanderTick) {
                        runtime.nextWebWanderTick = this.spider.tickCount + 25L + this.spider.getRandom().nextInt(25);
                        MinminHordeManager.pickCalmNestCrawlTarget(level, nest, this.spider.getRandom(), runtime);
                    }
                    return;
                }
                runtime.calmNestCrawling = false;
            }
        }

        // Between decision ticks, continue lightweight direct MoveControl steering if unobstructed
        if (this.directSteerActive) {
            if (this.spider.horizontalCollision || this.spider.isClimbing()) {
                this.directSteerActive = false;
                runtime.nextPatrolRepathTick = this.spider.tickCount;
            } else if (this.spider.tickCount < runtime.nextPatrolRepathTick) {
                runtime.setDesiredMove(this.directTargetX, this.directTargetY, this.directTargetZ);
                this.spider.getMoveControl().setWantedPosition(
                        this.directTargetX, this.directTargetY, this.directTargetZ, this.directSpeed);
                return;
            }
        } else if (this.spider.tickCount < runtime.nextPatrolRepathTick && !this.spider.getNavigation().isDone()) {
            return;
        }

        MinminHordeManager.HordeRecord horde = MinminHordeManager.getAndRefreshHorde(level, runtime, gameTime);
        if (horde == null) {
            this.directSteerActive = false;
            runtime.clearDesiredMove();
            return;
        }

        // 1. Validate / claim cobweb nest (strictly 1 horde per cobweb!), crawl inside nest when calm,
        //    and enforce strict 10-block tether around the nest!
        horde.scratchPos.set(Mth.floor(horde.centroidX), Mth.floor(horde.centroidY), Mth.floor(horde.centroidZ));
        BlockPos nest = MinminHordeManager.getOrAssignNest(level, horde, horde.scratchPos, gameTime);
        if (nest != null) {
            double nx = nest.getX() + 0.5;
            double ny = nest.getY() + 0.4;
            double nz = nest.getZ() + 0.5;
            double ndx = this.spider.getX() - nx;
            double ndy = this.spider.getY() - (nest.getY() + 0.5);
            double ndz = this.spider.getZ() - nz;
            double nestDistSqr = ndx * ndx + ndy * ndy + ndz * ndz;

            // Already inside our nest (or connected cobweb cluster) with no enemies -> crawl freely inside the web!
            if (nestDistSqr <= 12.25 && MinminSpiderController.isInsideCobweb(level, this.spider, runtime.scratchPos)) {
                this.directSteerActive = false;
                if (!this.spider.getNavigation().isDone()) {
                    this.spider.getNavigation().stop();
                }
                runtime.calmNestCrawling = true;
                runtime.nextWebWanderTick = this.spider.tickCount + 25L + this.spider.getRandom().nextInt(25);
                MinminHordeManager.pickCalmNestCrawlTarget(level, nest, this.spider.getRandom(), runtime);
                return;
            }

            // Outside the cobweb nest while no enemies are around:
            // (a) Elevated cobweb with a pillar/wall climb route -> stay on the 3-stage climb route all the way up!
            if (nest.getY() > this.spider.getY() + 0.10) {
                MinminHordeManager.NestClimbRoute route =
                        MinminHordeManager.getOrFindNestClimbRoute(level, horde, nest, gameTime);
                if (route != null) {
                    double dirX = route.wallX - route.entryAirX;
                    double dirZ = route.wallZ - route.entryAirZ;
                    double faceX = route.entryAirX + 0.5 + dirX * 0.42;
                    double faceZ = route.entryAirZ + 0.5 + dirZ * 0.42;
                    double dxFace = faceX - this.spider.getX();
                    double dzFace = faceZ - this.spider.getZ();
                    double distFaceSqr = dxFace * dxFace + dzFace * dzFace;

                    if (this.spider.getY() >= route.targetY + 0.10) {
                        // Stage 3: reached cobweb height -> step smoothly right into the cobweb!
                        double cwX = route.cobwebEntry.getX() + 0.5;
                        double cwY = route.cobwebEntry.getY() + 0.35;
                        double cwZ = route.cobwebEntry.getZ() + 0.5;
                        this.directSteerActive = false;
                        if (!this.spider.getNavigation().isDone()) {
                            this.spider.getNavigation().stop();
                        }
                        runtime.setDesiredMove(cwX, cwY, cwZ);
                        this.spider.getMoveControl().setWantedPosition(cwX, cwY, cwZ, 0.9);
                        runtime.nextPatrolRepathTick = this.spider.tickCount + 1L;
                        return;
                    }

                    if (distFaceSqr <= 0.36) {
                        // Stage 2: pressed against the pillar/wall face -> climb straight UP smoothly (no air jump!)
                        this.directSteerActive = false;
                        if (!this.spider.getNavigation().isDone()) {
                            this.spider.getNavigation().stop();
                        }
                        double pushX = route.wallX + 0.5;
                        double pushZ = route.wallZ + 0.5;
                        runtime.setDesiredMove(pushX, route.targetY + 0.35, pushZ);
                        this.spider.getMoveControl().setWantedPosition(pushX, this.spider.getY(), pushZ, 0.9);
                        if (this.spider.horizontalCollision || distFaceSqr <= 0.20) {
                            this.spider.setDeltaMovement(dirX * 0.08, 0.18, dirZ * 0.08);
                            runtime.webClimbingUntilTick = this.spider.tickCount + 3L;
                        }
                        runtime.nextPatrolRepathTick = this.spider.tickCount + 1L;
                        return;
                    }

                    // Stage 1: walk along the floor straight to the pillar base (at baseY, never jumping at air!)
                    double speed = nestDistSqr > MinminSpiderMath.NEST_RETURN_TRIGGER_SQR ? 1.0 : 0.9;
                    runtime.setDesiredMove(faceX, route.baseY, faceZ);
                    if (tryDirectSteer(level, runtime, faceX, route.baseY, faceZ, speed, DIRECT_RETURN_MAX_DIST_SQR)) {
                        return;
                    }
                    this.directSteerActive = false;
                    runtime.nextPatrolRepathTick =
                            this.spider.tickCount + REPATH_INTERVAL_TICKS + (this.spider.getId() & 3);
                    this.spider.getNavigation().moveTo(faceX, route.baseY, faceZ, speed);
                    return;
                }
            }

            // (b) Floor/step-level cobweb (no elevated pillar route needed) -> walk straight into the cobweb!
            if (nest.getY() <= this.spider.getY() + 1.0) {
                double speed = nestDistSqr > MinminSpiderMath.NEST_RETURN_TRIGGER_SQR ? 1.0 : 0.85;
                runtime.setDesiredMove(nx, ny, nz);
                if (tryDirectSteer(level, runtime, nx, ny, nz, speed, DIRECT_RETURN_MAX_DIST_SQR)) {
                    return;
                }
                this.directSteerActive = false;
                runtime.nextPatrolRepathTick =
                        this.spider.tickCount + REPATH_INTERVAL_TICKS + (this.spider.getId() & 3);
                this.spider.getNavigation().moveTo(nx, ny, nz, speed);
                return;
            }

            // (c) Floating mid-air cobweb with no climbable pillar/wall: honor 10-block tether calmly beneath it
            double horizNestSqr = ndx * ndx + ndz * ndz;
            if (nestDistSqr > MinminSpiderMath.NEST_RETURN_TRIGGER_SQR || horizNestSqr > 20.25) {
                double ry = Math.min(this.spider.getY(), nest.getY());
                runtime.setDesiredMove(nx, ry, nz);
                if (tryDirectSteer(level, runtime, nx, ry, nz, 1.0, DIRECT_RETURN_MAX_DIST_SQR)) {
                    return;
                }
                this.directSteerActive = false;
                runtime.nextPatrolRepathTick =
                        this.spider.tickCount + REPATH_INTERVAL_TICKS + (this.spider.getId() & 3);
                this.spider.getNavigation().moveTo(nx, ry, nz, 1.0);
                return;
            }
        }

        // 2. Cohesive horde patrol: leader steers a dry open-air waypoint (strictly <= 8 blocks from nest if bound)
        CaveSpider leader = horde.leader;
        if (leader == null || leader == this.spider) {
            this.directSteerActive = false;
            runtime.nextPatrolRepathTick =
                    this.spider.tickCount + REPATH_INTERVAL_TICKS + (this.spider.getId() & 3);
            Vec3 patrol = MinminHordeManager.getOrPickPatrolTarget(level, horde, this.spider, gameTime);
            if (patrol != null) {
                runtime.setDesiredMove(patrol.x, patrol.y, patrol.z);
                this.spider.getNavigation().moveTo(patrol.x, patrol.y, patrol.z, 0.85);
            } else {
                runtime.clearDesiredMove();
            }
            return;
        }

        // Followers stay tightly grouped around leader / patrol target (while respecting the 10-block nest tether)
        double distToLeaderSqr = this.spider.distanceToSqr(leader);
        if (distToLeaderSqr > MinminSpiderMath.HORDE_FOLLOW_STOP_DIST_SQR) {
            double speed = distToLeaderSqr > MinminSpiderMath.HORDE_REGROUP_DIST_SQR ? 1.0 : 0.85;
            double offsetAngle = (this.spider.getId() * 1.6180339) % (Math.PI * 2.0);
            double offsetDist = 0.5 + (this.spider.getId() % 3) * 0.45;
            double tx = leader.getX() + Math.cos(offsetAngle) * offsetDist;
            double ty = leader.getY();
            double tz = leader.getZ() + Math.sin(offsetAngle) * offsetDist;
            if (nest != null && !MinminSpiderMath.isWithinNestTether(
                    tx, ty, tz, nest.getX(), nest.getY(), nest.getZ())) {
                tx = nest.getX() + 0.5;
                tz = nest.getZ() + 0.5;
            }
            runtime.setDesiredMove(tx, ty, tz);
            if (tryDirectSteer(level, runtime, tx, ty, tz, speed, DIRECT_FOLLOW_MAX_DIST_SQR)) {
                return;
            }
            this.directSteerActive = false;
            runtime.nextPatrolRepathTick =
                    this.spider.tickCount + REPATH_INTERVAL_TICKS + (this.spider.getId() & 3);
            if (!MinminSpiderController.isFluidHazardous(
                    level, Mth.floor(tx), Mth.floor(ty), Mth.floor(tz), runtime.scratchPos)) {
                this.spider.getNavigation().moveTo(tx, ty, tz, speed);
            } else {
                this.spider.getNavigation().moveTo(leader, speed);
            }
        } else {
            @Nullable Vec3 patrol = horde.patrolTarget;
            if (patrol != null && gameTime < horde.patrolExpiresTick) {
                runtime.setDesiredMove(patrol.x, patrol.y, patrol.z);
                if (tryDirectSteer(level, runtime, patrol.x, patrol.y, patrol.z, 0.85, DIRECT_FOLLOW_MAX_DIST_SQR)) {
                    return;
                }
                this.directSteerActive = false;
                runtime.nextPatrolRepathTick =
                        this.spider.tickCount + REPATH_INTERVAL_TICKS + (this.spider.getId() & 3);
                this.spider.getNavigation().moveTo(patrol.x, patrol.y, patrol.z, 0.85);
            } else {
                this.directSteerActive = false;
                runtime.clearDesiredMove();
                runtime.nextPatrolRepathTick = this.spider.tickCount + DIRECT_DECISION_INTERVAL_TICKS;
            }
        }
    }

    private boolean tryDirectSteer(
            ServerLevel level,
            MinminRuntimeState runtime,
            double tx,
            double ty,
            double tz,
            double speed,
            double maxDistSqr
    ) {
        if (this.spider.horizontalCollision
                || this.spider.isClimbing()
                || Math.abs(ty - this.spider.getY()) > 1.2) {
            return false;
        }
        double dx = tx - this.spider.getX();
        double dz = tz - this.spider.getZ();
        if (dx * dx + dz * dz > maxDistSqr) {
            return false;
        }
        if (!MinminSpiderController.isDirectStepSafeFromFluid(level, this.spider, runtime.scratchPos, tx, tz)) {
            return false;
        }
        if (!this.spider.getNavigation().isDone()) {
            this.spider.getNavigation().stop();
        }
        this.directSteerActive = true;
        this.directTargetX = tx;
        this.directTargetY = ty;
        this.directTargetZ = tz;
        this.directSpeed = speed;
        runtime.setDesiredMove(tx, ty, tz);
        runtime.nextPatrolRepathTick =
                this.spider.tickCount + DIRECT_DECISION_INTERVAL_TICKS + (this.spider.getId() & 3);
        this.spider.getMoveControl().setWantedPosition(tx, ty, tz, speed);
        return true;
    }
}

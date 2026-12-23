package yourclient;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class YourClientMod implements ClientModInitializer {

    public static final String MOD_ID = "yourclient";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    public static final ModuleManager MODULE_MANAGER = new ModuleManager();

    public enum Category {
        RENDER("Render"), MISC("Misc");
        public final String displayName;
        Category(String displayName) { this.displayName = displayName; }
    }

    public static abstract class Setting<T> {
        public final String name;
        public T value;
        public Setting(String name, T defaultValue) {
            this.name = name;
            this.value = defaultValue;
        }
    }

    public static class NumberSetting extends Setting<Double> {
        public final double min, max, step;
        public NumberSetting(String name, double def, double min, double max, double step) {
            super(name, def);
            this.min = min; this.max = max; this.step = step;
        }
    }

    public static abstract class Module {
        public final String name, description;
        public final Category category;
        public boolean enabled = false;
        public final List<Setting<?>> settings = new ArrayList<>();

        public Module(String name, String description, Category category) {
            this.name = name;
            this.description = description;
            this.category = category;
        }

        protected <T extends Setting<?>> T add(T setting) {
            settings.add(setting);
            return setting;
        }

        public void onTick() {}
        public void onEnable() {}
        public void onDisable() {}

        public void toggle() {
            enabled = !enabled;
            if (enabled) onEnable(); else onDisable();
        }
    }

    public static class ModuleManager {
        private final List<Module> modules = new ArrayList<>();

        public void register(Module m) { modules.add(m); }
        public List<Module> getModules() { return modules; }

        public void onTick() {
            for (Module m : modules) {
                if (m.enabled) m.onTick();
            }
        }

        public <T extends Module> T get(Class<T> clazz) {
            for (Module m : modules) if (clazz.isInstance(m)) return clazz.cast(m);
            return null;
        }
    }

    public static class MobOutlineModule extends Module {
        public final NumberSetting range = add(new NumberSetting("Range", 64, 8, 256, 8));
        private final Set<Entity> activeGlow = new HashSet<>();

        public MobOutlineModule() {
            super("MobOutline", "Umrandet Mobs durch Waende", Category.RENDER);
        }

        @Override
        public void onTick() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return;

            double r = range.value;
            AABB box = mc.player.getBoundingBox().inflate(r);
            List<LivingEntity> nearby = mc.level.getEntitiesOfClass(LivingEntity.class, box);

            Set<Entity> nowGlowing = new HashSet<>();
            for (LivingEntity le : nearby) {
                if (le == mc.player) continue;
                if (le.distanceToSqr(mc.player) > r * r) continue;
                if (!le.isCurrentlyGlowing()) {
                    le.setGlowingTag(true);
                    nowGlowing.add(le);
                }
            }

            for (Entity old : activeGlow) {
                if (!nowGlowing.contains(old) && old != null) {
                    old.setGlowingTag(false);
                }
            }
            activeGlow.clear();
            activeGlow.addAll(nowGlowing);
        }

        @Override
        public void onDisable() {
            for (Entity e : activeGlow) if (e != null) e.setGlowingTag(false);
            activeGlow.clear();
        }
    }

    public static class BlockOutlineModule extends Module {
        public final NumberSetting range = add(new NumberSetting("Range", 32, 8, 128, 8));
        public final Set<Block> trackedBlocks = new HashSet<>();
        public final List<BlockPos> found = new ArrayList<>();
        private int scanCooldown = 0;

        public BlockOutlineModule() {
            super("BlockOutline", "Umrandet Bloecke durch Waende", Category.RENDER);
            trackedBlocks.add(Blocks.DIAMOND_ORE);
            trackedBlocks.add(Blocks.DEEPSLATE_DIAMOND_ORE);
            trackedBlocks.add(Blocks.ANCIENT_DEBRIS);
            trackedBlocks.add(Blocks.EMERALD_ORE);
            trackedBlocks.add(Blocks.CHEST);
        }

        @Override
        public void onTick() {
            if (scanCooldown > 0) { scanCooldown--; return; }
            scanCooldown = 20;
            scan();
        }

        private void scan() {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (level == null || mc.player == null) return;

            found.clear();
            BlockPos center = mc.player.blockPosition();
            int r = range.value.intValue();

            int minCX = (center.getX() - r) >> 4;
            int maxCX = (center.getX() + r) >> 4;
            int minCZ = (center.getZ() - r) >> 4;
            int maxCZ = (center.getZ() + r) >> 4;

            int minY = Math.max(level.getMinBuildHeight(), center.getY() - r);
            int maxY = Math.min(level.getMaxBuildHeight() - 1, center.getY() + r);

            for (int cx = minCX; cx <= maxCX; cx++) {
                for (int cz = minCZ; cz <= maxCZ; cz++) {
                    if (!level.hasChunk(cx, cz)) continue;
                    ChunkAccess chunk = level.getChunk(cx, cz);

                    for (int x = 0; x < 16; x++) {
                        for (int z = 0; z < 16; z++) {
                            for (int y = minY; y <= maxY; y++) {
                                BlockPos pos = new BlockPos(cx * 16 + x, y, cz * 16 + z);
                                if (pos.distSqr(center) > (double) r * r) continue;
                                if (trackedBlocks.contains(chunk.getBlockState(pos).getBlock())) {
                                    found.add(pos);
                                }
                            }
                        }
                    }
                }
            }
        }

        public void render(PoseStack matrices, Camera camera, MultiBufferSource consumers) {
            if (found.isEmpty() || matrices == null) return;

            Vec3 camPos = camera.getPosition();
            VertexConsumer vc = consumers.getBuffer(RenderType.lines());

            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);

            matrices.pushPose();
            matrices.translate(-camPos.x, -camPos.y, -camPos.z);

            for (BlockPos pos : found) {
                AABB box = new AABB(pos).inflate(0.005);
                LevelRenderer.renderLineBox(matrices, vc, box, 1f, 0.2f, 0.2f, 1f);
            }

            matrices.popPose();

            if (consumers instanceof MultiBufferSource.BufferSource bufSrc) {
                bufSrc.endBatch(RenderType.lines());
            }

            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
        }
    }

    @Override
    public void onInitializeClient() {
        MobOutlineModule mob = new MobOutlineModule();
        mob.enabled = true;
        MODULE_MANAGER.register(mob);

        BlockOutlineModule blk = new BlockOutlineModule();
        blk.enabled = true;
        MODULE_MANAGER.register(blk);

        ClientTickEvents.END_CLIENT_TICK.register(client -> MODULE_MANAGER.onTick());

        WorldRenderEvents.LAST.register(context -> {
            BlockOutlineModule bom = MODULE_MANAGER.get(BlockOutlineModule.class);
            if (bom != null && bom.enabled) {
                bom.render(context.matrixStack(), context.camera(), context.consumers());
            }
        });

        LOGGER.info("[YourClient] geladen mit {} Modulen", MODULE_MANAGER.getModules().size());
    }
}

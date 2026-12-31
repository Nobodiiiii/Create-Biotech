package com.nobodiiiii.createbiotech.content.cardboardbox;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.entity.SlimeBionicRenderer;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Render-thread-only cache and cooperative scheduler for captured entity icons.
 * <p>
 * Icons are prepared on demand, once per captured entity and box face: the
 * entity is constructed, its geometry measured, and the clipped face icon baked
 * into a {@link BakedCapturedEntityIcon}. Per-frame rendering only replays
 * baked meshes; entity construction, measurement, and baking stay on the render
 * thread behind a per-frame budget. Prototype icons (spawn-egg style boxes with
 * no per-instance NBT) are level-independent and survive dimension changes;
 * everything level-bound is dropped when the level goes away.
 */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID, value = Dist.CLIENT)
public final class CapturedEntityRenderManager {
	private static final Logger LOGGER = LogUtils.getLogger();

	private static final int ENTITY_CACHE_CAPACITY = 64;
	private static final int ICON_CACHE_CAPACITY = 1_024;
	private static final int FAILURE_CACHE_CAPACITY = 256;
	private static final int PENDING_CAPACITY = 512;
	private static final long ENTITY_IDLE_NANOS = 60L * 1_000_000_000L;
	private static final long ICON_IDLE_NANOS = 10L * 60L * 1_000_000_000L;
	private static final long FAILURE_RETRY_NANOS = 30L * 1_000_000_000L;
	private static final long REQUEST_IDLE_NANOS = 2L * 1_000_000_000L;
	private static final long PRUNE_INTERVAL_NANOS = 1_000_000_000L;
	private static final long TARGET_FRAME_NANOS = 18_500_000L;
	private static final long MIN_PREPARATION_BUDGET_NANOS = 250_000L;
	private static final long GAME_PREPARATION_BUDGET_NANOS = 750_000L;
	private static final long SCREEN_PREPARATION_BUDGET_NANOS = 1_500_000L;

	private static final BoundedLruMap<RenderKey, CacheEntry<LivingEntity>> ENTITY_CACHE =
		new BoundedLruMap<>(ENTITY_CACHE_CAPACITY);
	private static final BoundedLruMap<RenderKey, CacheEntry<IconAssets>> ICON_CACHE =
		new BoundedLruMap<>(ICON_CACHE_CAPACITY);
	private static final BoundedLruMap<RenderKey, Long> FAILURE_CACHE =
		new BoundedLruMap<>(FAILURE_CACHE_CAPACITY);
	private static final BoundedLruMap<RenderKey, PendingRequest> PENDING =
		new BoundedLruMap<>(PENDING_CAPACITY);

	@Nullable
	private static Level activeLevel;
	private static boolean expectingWorldRender;
	private static long lastFrameNanos;
	private static long lastPruneNanos;
	private static double averageFrameNanos = 16_666_667.0d;

	private CapturedEntityRenderManager() {
	}

	@Nullable
	static BakedCapturedEntityIcon getOrSchedule(CapturedEntityBoxHelper.CapturedEntityRenderData renderData,
		boolean largeFace, RequestPriority priority) {
		return getOrSchedule(renderData, largeFace ? Target.LARGE : Target.SMALL, priority);
	}

	/** Full models share the box renderer's entity cache, preparation budget and reload lifetime. */
	@Nullable
	static BakedCapturedEntityIcon getOrScheduleBody(CapturedEntityBoxHelper.CapturedEntityRenderData data) {
		return getOrSchedule(data, Target.BODY, RequestPriority.GUI);
	}

	/** The quill and chamber always request the same resting mesh, independent of the viewer. */
	@Nullable
	static BakedCapturedEntityIcon getOrScheduleCultivation(CapturedEntityBoxHelper.CapturedEntityRenderData data) {
		return getOrSchedule(data, Target.CULTIVATION, RequestPriority.WORLD);
	}

	@Nullable
	private static BakedCapturedEntityIcon getOrSchedule(CapturedEntityBoxHelper.CapturedEntityRenderData renderData,
		Target target, RequestPriority priority) {
		// Box callers apply their display setting. Greenprints share this cache independently.
		Minecraft minecraft = Minecraft.getInstance();
		Level level = minecraft.level;
		if (level == null)
			return null;

		ensureLevel(level);
		long now = System.nanoTime();
		RenderKey key = RenderKey.of(renderData);
		Long retryAtNanos = FAILURE_CACHE.get(key);
		if (retryAtNanos != null) {
			if (now < retryAtNanos)
				return null;
			FAILURE_CACHE.remove(key);
		}

		IconAssets assets = getCached(ICON_CACHE, key, now);
		if (assets != null) {
			BakedCapturedEntityIcon icon = assets.models.get(target);
			if (icon != null)
				return icon;
		}

		enqueue(key, renderData, target, priority, now);
		return null;
	}

	public static void clearForResourceReload() {
		clearAll();
	}

	@SubscribeEvent
	public static void onFrameStart(RenderFrameEvent.Pre event) {
		expectingWorldRender = true;
	}

	@SubscribeEvent
	public static void onWorldRender(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL)
			return;
		// Like the surgical table, handle replay passes that skip the outer frame events.
		// Chambers enqueue meshes during block entity rendering, so advance them after the level.
		if (!expectingWorldRender && !PENDING.isEmpty())
			finishFrame();
		expectingWorldRender = false;
	}

	@SubscribeEvent
	public static void onRenderFrame(RenderFrameEvent.Post event) {
		expectingWorldRender = false;
		finishFrame();
	}

	private static void finishFrame() {
		Minecraft minecraft = Minecraft.getInstance();
		Level level = minecraft.level;
		if (level == null || minecraft.player == null) {
			if (activeLevel != null)
				clearLevelBound();
			return;
		}

		ensureLevel(level);
		long now = System.nanoTime();
		updateFrameTiming(now);
		if (now - lastPruneNanos >= PRUNE_INTERVAL_NANOS) {
			lastPruneNanos = now;
			pruneExpiredEntries(now);
		}
		processPending(minecraft, now);
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		clearLevelBound();
	}

	private static void updateFrameTiming(long now) {
		if (lastFrameNanos != 0L) {
			long duration = Math.min(now - lastFrameNanos, 250_000_000L);
			averageFrameNanos += (duration - averageFrameNanos) * 0.1d;
		}
		lastFrameNanos = now;
	}

	private static void ensureLevel(Level level) {
		if (activeLevel == level)
			return;
		clearLevelBound();
		activeLevel = level;
	}

	private static void enqueue(RenderKey key, CapturedEntityBoxHelper.CapturedEntityRenderData renderData,
		Target target, RequestPriority priority, long now) {
		PendingRequest current = PENDING.get(key);
		if (current == null) {
			PENDING.put(key, new PendingRequest(renderData, target, priority, now));
			return;
		}

		current.lastRequestedNanos = now;
		current.targets.add(target);
		if (priority.weight > current.priority.weight)
			current.priority = priority;
	}

	private static void processPending(Minecraft minecraft, long startNanos) {
		if (PENDING.isEmpty())
			return;

		Level level = activeLevel;
		if (level == null)
			return;

		long configuredBudget = minecraft.screen == null
			? GAME_PREPARATION_BUDGET_NANOS : SCREEN_PREPARATION_BUDGET_NANOS;
		long measuredHeadroom = Math.max(MIN_PREPARATION_BUDGET_NANOS,
			(long) ((TARGET_FRAME_NANOS - averageFrameNanos) * 0.25d));
		long budget = Math.min(configuredBudget, measuredHeadroom);
		int maxTasks = minecraft.screen == null ? 1 : 2;
		int completed = 0;

		PendingSelection selection = selectPending(startNanos);
		while (selection != null && completed < maxTasks) {
			boolean finished = prepare(selection.key, selection.request, level);
			if (finished)
				PENDING.remove(selection.key);
			completed++;
			// A heavy request advances at most one stage in a frame, even when there
			// appears to be enough headroom for another task.
			if (!finished || System.nanoTime() - startNanos >= budget)
				break;

			selection = selectPending(startNanos);
		}
	}

	@Nullable
	private static PendingSelection selectPending(long now) {
		RenderKey selectedKey = null;
		PendingRequest selected = null;
		Iterator<Map.Entry<RenderKey, PendingRequest>> iterator = PENDING.entrySet()
			.iterator();
		while (iterator.hasNext()) {
			Map.Entry<RenderKey, PendingRequest> entry = iterator.next();
			PendingRequest request = entry.getValue();
			if (now - request.lastRequestedNanos > REQUEST_IDLE_NANOS) {
				iterator.remove();
				continue;
			}

			if (selected == null || request.priority.weight > selected.priority.weight
				|| request.priority == selected.priority
					&& request.lastRequestedNanos > selected.lastRequestedNanos) {
				selectedKey = entry.getKey();
				selected = request;
			}
		}
		return selected == null ? null : new PendingSelection(selectedKey, selected);
	}

	private static boolean prepare(RenderKey key, PendingRequest request, Level level) {
		try {
			long now = System.nanoTime();
			LivingEntity entity = getCached(ENTITY_CACHE, key, now);
			if (entity == null) {
				Entity loaded = CapturedEntityBoxHelper.createCapturedEntity(request.renderData, level);
				if (!(loaded instanceof LivingEntity living))
					throw new IllegalStateException(
						"Captured entity is not a living entity: " + request.renderData.entityId());
				stabilize(living);
				ENTITY_CACHE.put(key, new CacheEntry<>(living, now));
				return false;
			}

			IconAssets assets = getCached(ICON_CACHE, key, now);
			if (assets == null) {
				if (entity instanceof SlimeBionicEntity bionic && !SlimeBionicRenderer.prepareBodyGeometry(bionic))
					return false;
				assets = new IconAssets();
				ICON_CACHE.put(key, new CacheEntry<>(assets, now));
			}
			Target target = request.targets.iterator().next();
			if (target == Target.BODY || target == Target.CULTIVATION) {
				assets.models.put(target, BakedCapturedEntityIcon.bakeBody(entity, target == Target.CULTIVATION));
			} else {
				if (assets.profile == null) {
					assets.profile = CapturedEntityBoxIconRenderer.prepareGeometry(entity);
					return false;
				}
				assets.models.put(target, CapturedEntityBoxIconRenderer.bakeIcon(entity, assets.profile, target == Target.LARGE));
			}
			request.targets.remove(target);
			return request.targets.isEmpty();
		} catch (RuntimeException exception) {
			FAILURE_CACHE.put(key, System.nanoTime() + FAILURE_RETRY_NANOS);
			LOGGER.warn("Unable to prepare captured entity icon for {}", request.renderData.entityId(), exception);
		}
		return true;
	}

	private static void stabilize(LivingEntity entity) {
		if (entity instanceof Mob mob)
			mob.setNoAi(true);
		// The cached entity is only a model source for box/item icons. Captured
		// commands or legacy data may still have CustomNameVisible set, but baking
		// that state would also capture the floating name plate as part of the icon
		// mesh.
		entity.setCustomNameVisible(false);
		entity.setSilent(true);
		entity.setOnGround(true);
		entity.setDeltaMovement(Vec3.ZERO);
		entity.tickCount = 0;
		entity.hurtTime = 0;
		entity.deathTime = 0;
		entity.hurtMarked = false;
		entity.setYRot(0.0f);
		entity.yRotO = 0.0f;
		entity.setXRot(0.0f);
		entity.xRotO = 0.0f;
		entity.setYBodyRot(0.0f);
		entity.yBodyRotO = 0.0f;
		entity.yHeadRot = 0.0f;
		entity.yHeadRotO = 0.0f;
	}

	@Nullable
	private static <T> T getCached(BoundedLruMap<RenderKey, CacheEntry<T>> cache, RenderKey key, long now) {
		CacheEntry<T> entry = cache.get(key);
		if (entry == null)
			return null;
		entry.lastAccessNanos = now;
		return entry.value;
	}

	private static void pruneExpiredEntries(long now) {
		pruneCache(ENTITY_CACHE, ENTITY_IDLE_NANOS, now);
		pruneCache(ICON_CACHE, ICON_IDLE_NANOS, now);
		FAILURE_CACHE.entrySet()
			.removeIf(entry -> now >= entry.getValue());
	}

	private static <T> void pruneCache(BoundedLruMap<RenderKey, CacheEntry<T>> cache, long maxIdleNanos, long now) {
		cache.entrySet()
			.removeIf(entry -> now - entry.getValue().lastAccessNanos > maxIdleNanos);
	}

	/**
	 * Drops everything tied to the active level: live entities (which pin their
	 * client level), pending requests and failures (whose render data may
	 * reference stacks from that level), and icons of captured entities.
	 * Prototype icons carry no level references and are kept.
	 */
	private static void clearLevelBound() {
		ENTITY_CACHE.clear();
		FAILURE_CACHE.clear();
		PENDING.clear();
		ICON_CACHE.entrySet()
			.removeIf(entry -> entry.getKey() instanceof CapturedContentKey);
		activeLevel = null;
		lastFrameNanos = 0L;
	}

	private static void clearAll() {
		clearLevelBound();
		ICON_CACHE.clear();
	}

	private enum Target {
		SMALL, LARGE, BODY, CULTIVATION
	}

	private static final class IconAssets {
		private final Map<Target, BakedCapturedEntityIcon> models = new EnumMap<>(Target.class);
		@Nullable
		private CapturedEntityBoxIconRenderer.GeometryProfile profile;
	}

	enum RequestPriority {
		WORLD(1),
		GUI(2),
		HELD(3);

		private final int weight;

		RequestPriority(int weight) {
			this.weight = weight;
		}

		static RequestPriority forDisplayContext(ItemDisplayContext context) {
			return switch (context) {
			case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND, THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> HELD;
			case GUI -> GUI;
			default -> WORLD;
			};
		}
	}

	private interface RenderKey {
		static RenderKey of(CapturedEntityBoxHelper.CapturedEntityRenderData renderData) {
			return renderData.prototype()
				? new PrototypeKey(renderData.entityId())
				: new CapturedContentKey(CapturedEntityBoxHelper.captureFingerprint(renderData));
		}
	}

	private record PrototypeKey(String entityId) implements RenderKey {
	}

	private record CapturedContentKey(com.google.common.hash.HashCode fingerprint) implements RenderKey {}

	private static final class PendingRequest {
		private final CapturedEntityBoxHelper.CapturedEntityRenderData renderData;
		private RequestPriority priority;
		private long lastRequestedNanos;
		private final EnumSet<Target> targets;

		private PendingRequest(CapturedEntityBoxHelper.CapturedEntityRenderData renderData, Target target,
			RequestPriority priority, long now) {
			this.renderData = renderData;
			this.priority = priority;
			lastRequestedNanos = now;
			targets = EnumSet.of(target);
		}
	}

	private record PendingSelection(RenderKey key, PendingRequest request) {
	}

	private static final class CacheEntry<T> {
		private final T value;
		private long lastAccessNanos;

		private CacheEntry(T value, long lastAccessNanos) {
			this.value = value;
			this.lastAccessNanos = lastAccessNanos;
		}
	}

	private static final class BoundedLruMap<K, V> extends LinkedHashMap<K, V> {
		private final int capacity;

		private BoundedLruMap(int capacity) {
			super(capacity, 0.75f, true);
			this.capacity = capacity;
		}

		@Override
		protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
			return size() > capacity;
		}
	}
}

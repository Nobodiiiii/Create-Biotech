package com.nobodiiiii.createbiotech.compat.iris;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import org.jetbrains.annotations.Nullable;

import com.mojang.logging.LogUtils;

import net.minecraft.client.renderer.MultiBufferSource;

/** Optional access to Iris's ordered batches, including its block entity buffer wrapper. */
public final class IrisRenderGroups {
	private static final Hooks HOOKS = resolve();

	private IrisRenderGroups() {}

	/** Local tint and pose wrappers forward grouping to the original output, but still receive every vertex. */
	public interface WrappedBuffer extends MultiBufferSource {
		MultiBufferSource delegate();
	}

	private static MultiBufferSource unwrap(MultiBufferSource buffer) {
		while (buffer instanceof WrappedBuffer wrapper)
			buffer = wrapper.delegate();
		return buffer;
	}

	@Nullable
	private static Hooks resolve() {
		try {
			Class<?> groupable = Class.forName("net.irisshaders.batchedentityrendering.impl.Groupable");
			return new Hooks(groupable, bind(groupable, "maybeStartGroup", boolean.class),
				bind(groupable, "endGroup", void.class));
		} catch (ClassNotFoundException ignored) {
			return null;
		} catch (ReflectiveOperationException | LinkageError e) {
			LogUtils.getLogger().warn("Could not resolve Iris render groups for layered entity rendering", e);
			return null;
		}
	}

	// Adapt the receiver once so replay needs neither reflective argument arrays nor boxed results.
	private static MethodHandle bind(Class<?> owner, String name, Class<?> result) throws ReflectiveOperationException {
		return MethodHandles.lookup().findVirtual(owner, name, MethodType.methodType(result))
			.asType(MethodType.methodType(result, MultiBufferSource.class));
	}

	/** Only the caller that opened a group may close it. An enclosing entity can already own one. */
	public static boolean maybeStartGroup(MultiBufferSource buffer) {
		if (HOOKS == null)
			return false;
		buffer = unwrap(buffer);
		if (!HOOKS.groupable.isInstance(buffer))
			return false;
		try {
			return (boolean) HOOKS.start.invokeExact(buffer);
		} catch (Throwable t) {
			throw new IllegalStateException("Could not start Iris render group", t);
		}
	}

	public static void endGroup(MultiBufferSource buffer) {
		try {
			HOOKS.end.invokeExact(unwrap(buffer));
		} catch (Throwable t) {
			throw new IllegalStateException("Could not end Iris render group", t);
		}
	}

	private record Hooks(Class<?> groupable, MethodHandle start, MethodHandle end) {}
}

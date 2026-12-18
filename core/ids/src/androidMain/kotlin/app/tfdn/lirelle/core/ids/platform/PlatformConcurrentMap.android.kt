package app.tfdn.lirelle.core.ids.platform

import java.util.concurrent.ConcurrentHashMap

@Suppress("TooManyFunctions")
actual class PlatformConcurrentMap<K : Any, V : Any> actual constructor() {
    private val delegate = ConcurrentHashMap<K, V>()

    actual operator fun get(key: K): V? = delegate[key]

    actual operator fun set(key: K, value: V) {
        delegate[key] = value
    }

    actual fun put(key: K, value: V): V? = delegate.put(key, value)

    actual fun putIfAbsent(key: K, value: V): V? = delegate.putIfAbsent(key, value)

    actual fun getOrPut(key: K, defaultValue: () -> V): V = delegate.getOrPut(key, defaultValue)

    actual fun computeIfAbsent(key: K, mapping: (K) -> V): V = delegate.computeIfAbsent(key, mapping)

    actual fun remove(key: K): V? = delegate.remove(key)

    actual fun remove(key: K, value: V): Boolean = delegate.remove(key, value)

    actual fun replace(key: K, oldValue: V, newValue: V): Boolean = delegate.replace(key, oldValue, newValue)

    actual fun clear() = delegate.clear()

    actual operator fun contains(key: K): Boolean = delegate.containsKey(key)

    actual val keys: Set<K> get() = delegate.keys

    actual val values: Collection<V> get() = delegate.values

    actual val entries: Set<Map.Entry<K, V>> get() = delegate.entries

    actual val size: Int get() = delegate.size

    actual fun isEmpty(): Boolean = delegate.isEmpty()

    actual fun isNotEmpty(): Boolean = delegate.isNotEmpty()

    actual fun toMap(): Map<K, V> = delegate.toMap()
}

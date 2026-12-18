package app.tfdn.lirelle.core.ids.platform

import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe mutable map for synchronous concurrent caches and registries.
 * Backed by [ConcurrentHashMap] on JVM/Android; isolated here so Phase 2 KMP can provide an iOS `actual`.
 */
@Suppress("TooManyFunctions")
class PlatformConcurrentMap<K : Any, V : Any> {
    private val delegate = ConcurrentHashMap<K, V>()

    operator fun get(key: K): V? = delegate[key]

    operator fun set(key: K, value: V) {
        delegate[key] = value
    }

    fun put(key: K, value: V): V? = delegate.put(key, value)

    fun putIfAbsent(key: K, value: V): V? = delegate.putIfAbsent(key, value)

    fun getOrPut(key: K, defaultValue: () -> V): V = delegate.getOrPut(key, defaultValue)

    fun computeIfAbsent(key: K, mapping: (K) -> V): V = delegate.computeIfAbsent(key, mapping)

    fun remove(key: K): V? = delegate.remove(key)

    fun remove(key: K, value: V): Boolean = delegate.remove(key, value)

    fun replace(key: K, oldValue: V, newValue: V): Boolean = delegate.replace(key, oldValue, newValue)

    fun clear() = delegate.clear()

    operator fun contains(key: K): Boolean = delegate.containsKey(key)

    val keys: Set<K> get() = delegate.keys

    val values: Collection<V> get() = delegate.values

    val entries: Set<Map.Entry<K, V>> get() = delegate.entries

    val size: Int get() = delegate.size

    fun isEmpty(): Boolean = delegate.isEmpty()

    fun isNotEmpty(): Boolean = delegate.isNotEmpty()

    fun toMap(): Map<K, V> = delegate.toMap()
}

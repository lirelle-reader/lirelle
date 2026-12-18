package app.tfdn.lirelle.core.ids.platform

/**
 * Thread-safe mutable map for synchronous concurrent caches and registries.
 */
@Suppress("TooManyFunctions")
expect class PlatformConcurrentMap<K : Any, V : Any>() {
    operator fun get(key: K): V?

    operator fun set(key: K, value: V)

    fun put(key: K, value: V): V?

    fun putIfAbsent(key: K, value: V): V?

    fun getOrPut(key: K, defaultValue: () -> V): V

    fun computeIfAbsent(key: K, mapping: (K) -> V): V

    fun remove(key: K): V?

    fun remove(key: K, value: V): Boolean

    fun replace(key: K, oldValue: V, newValue: V): Boolean

    fun clear()

    operator fun contains(key: K): Boolean

    val keys: Set<K>

    val values: Collection<V>

    val entries: Set<Map.Entry<K, V>>

    val size: Int

    fun isEmpty(): Boolean

    fun isNotEmpty(): Boolean

    fun toMap(): Map<K, V>
}

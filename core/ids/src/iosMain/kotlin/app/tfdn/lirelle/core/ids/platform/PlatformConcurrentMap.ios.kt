package app.tfdn.lirelle.core.ids.platform

import platform.Foundation.NSRecursiveLock

@Suppress("TooManyFunctions")
actual class PlatformConcurrentMap<K : Any, V : Any> actual constructor() {
    private val lock = NSRecursiveLock()
    private val delegate = LinkedHashMap<K, V>()

    private inline fun <T> withLock(block: () -> T): T {
        lock.lock()
        try {
            return block()
        } finally {
            lock.unlock()
        }
    }

    actual operator fun get(key: K): V? = withLock { delegate[key] }

    actual operator fun set(key: K, value: V) {
        withLock { delegate[key] = value }
    }

    actual fun put(key: K, value: V): V? = withLock { delegate.put(key, value) }

    actual fun putIfAbsent(key: K, value: V): V? = withLock {
        val existing = delegate[key]
        if (existing == null) {
            delegate[key] = value
        }
        existing
    }

    actual fun getOrPut(key: K, defaultValue: () -> V): V = withLock {
        delegate.getOrPut(key, defaultValue)
    }

    actual fun computeIfAbsent(key: K, mapping: (K) -> V): V = withLock {
        delegate[key] ?: mapping(key).also { delegate[key] = it }
    }

    actual fun remove(key: K): V? = withLock { delegate.remove(key) }

    actual fun remove(key: K, value: V): Boolean = withLock {
        if (delegate[key] == value) {
            delegate.remove(key)
            true
        } else {
            false
        }
    }

    actual fun replace(key: K, oldValue: V, newValue: V): Boolean = withLock {
        if (delegate[key] == oldValue) {
            delegate[key] = newValue
            true
        } else {
            false
        }
    }

    actual fun clear() {
        withLock { delegate.clear() }
    }

    actual operator fun contains(key: K): Boolean = withLock { delegate.containsKey(key) }

    actual val keys: Set<K> get() = withLock { delegate.keys.toSet() }

    actual val values: Collection<V> get() = withLock { delegate.values.toList() }

    actual val entries: Set<Map.Entry<K, V>> get() = withLock { delegate.toMap().entries }

    actual val size: Int get() = withLock { delegate.size }

    actual fun isEmpty(): Boolean = withLock { delegate.isEmpty() }

    actual fun isNotEmpty(): Boolean = withLock { delegate.isNotEmpty() }

    actual fun toMap(): Map<K, V> = withLock { delegate.toMap() }
}

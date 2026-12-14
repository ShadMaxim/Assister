package app.assister.core.auth

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Секрет хранится в macOS Keychain; пароль пользователя в запись не входит. */
class MacProtectedSessionStore : ProtectedSessionStore {
    private val implementation by lazy { MacKeychain() }
    override suspend fun read(): ProtectedSessionRead = withContext(Dispatchers.IO) {
        runCatching { implementation.read() }.getOrDefault(ProtectedSessionRead.Unavailable)
    }
    override suspend fun write(value: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { implementation.write(value) }.getOrDefault(false)
    }
    override suspend fun clear(): Boolean = withContext(Dispatchers.IO) {
        runCatching { implementation.clear() }.getOrDefault(false)
    }
}

/** testKeychain используется только тестами с отдельно созданной временной связкой. */
internal class MacKeychain(private val testKeychain: Pointer? = null) {
    private val lock = Any()
    private val cf = Native.load("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation", CoreFoundation::class.java)
    private val security = Native.load("/System/Library/Frameworks/Security.framework/Security", Security::class.java)
    private val cfLibrary = NativeLibrary.getInstance("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation")
    private val secLibrary = NativeLibrary.getInstance("/System/Library/Frameworks/Security.framework/Security")
    private fun symbol(name: String): Pointer = secLibrary.getGlobalVariableAddress(name).getPointer(0)

    fun read(): ProtectedSessionRead = synchronized(lock) {
        usingQuery { query ->
            cf.CFDictionarySetValue(query, symbol("kSecReturnData"), cfLibrary.getGlobalVariableAddress("kCFBooleanTrue").getPointer(0))
            cf.CFDictionarySetValue(query, symbol("kSecMatchLimit"), symbol("kSecMatchLimitOne"))
            val result = PointerByReference()
            when (security.SecItemCopyMatching(query, result)) {
                NOT_FOUND -> ProtectedSessionRead.Missing
                OK -> {
                    val data = result.value ?: return@usingQuery ProtectedSessionRead.Unavailable
                    try {
                        val size = cf.CFDataGetLength(data)
                        if (size < 1 || size > MAX_BYTES) return@usingQuery ProtectedSessionRead.Unavailable
                        val bytes = cf.CFDataGetBytePtr(data).getByteArray(0, size.toInt())
                        try {
                            ProtectedSessionRead.Found(bytes.decodeToString(throwOnInvalidSequence = true))
                        } catch (_: CharacterCodingException) {
                            ProtectedSessionRead.Unavailable
                        } finally {
                            bytes.fill(0)
                        }
                    } finally { cf.CFRelease(data) }
                }
                else -> ProtectedSessionRead.Unavailable
            }
        }
    }

    fun write(value: String): Boolean = synchronized(lock) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) return@synchronized false
        val data = requireNotNull(cf.CFDataCreate(null, bytes, bytes.size.toLong()))
        try {
            usingQuery { query ->
                val attributes = dictionary()
                try {
                    cf.CFDictionarySetValue(attributes, symbol("kSecValueData"), data)
                    val status = security.SecItemUpdate(query, attributes)
                    if (status == OK) true
                    else if (status == NOT_FOUND) {
                        val add = usingQuery(adding = true) { addQuery ->
                            cf.CFDictionarySetValue(addQuery, symbol("kSecValueData"), data)
                            security.SecItemAdd(addQuery, null)
                        }
                        add == OK || (add == DUPLICATE && security.SecItemUpdate(query, attributes) == OK)
                    } else false
                } finally { cf.CFRelease(attributes) }
            }
        } finally { cf.CFRelease(data); bytes.fill(0) }
    }

    fun clear(): Boolean = synchronized(lock) {
        usingQuery { query -> security.SecItemDelete(query).let { it == OK || it == NOT_FOUND } }
    }

    private fun <T> usingQuery(adding: Boolean = false, block: (Pointer) -> T): T {
        val query = dictionary()
        val service = requireNotNull(cf.CFStringCreateWithCString(null, "app.assister.auth", UTF8))
        val account = requireNotNull(cf.CFStringCreateWithCString(null, "session.v1", UTF8))
        var searchList: Pointer? = null
        try {
            cf.CFDictionarySetValue(query, symbol("kSecClass"), symbol("kSecClassGenericPassword"))
            cf.CFDictionarySetValue(query, symbol("kSecAttrService"), service)
            cf.CFDictionarySetValue(query, symbol("kSecAttrAccount"), account)
            if (testKeychain != null && adding) cf.CFDictionarySetValue(query, symbol("kSecUseKeychain"), testKeychain)
            if (testKeychain != null && !adding) {
                val values = Memory(Native.POINTER_SIZE.toLong()).apply { setPointer(0, testKeychain) }
                searchList = requireNotNull(cf.CFArrayCreate(null, values, 1, cfLibrary.getGlobalVariableAddress("kCFTypeArrayCallBacks")))
                cf.CFDictionarySetValue(query, symbol("kSecMatchSearchList"), searchList)
            }
            return block(query)
        } finally {
            if (searchList != null) cf.CFRelease(searchList)
            cf.CFRelease(account)
            cf.CFRelease(service)
            cf.CFRelease(query)
        }
    }

    private fun dictionary(): Pointer = requireNotNull(cf.CFDictionaryCreateMutable(
        allocator = null,
        capacity = 0,
        keys = cfLibrary.getGlobalVariableAddress("kCFTypeDictionaryKeyCallBacks"),
        values = cfLibrary.getGlobalVariableAddress("kCFTypeDictionaryValueCallBacks"),
    ))

    internal interface CoreFoundation : Library {
        fun CFDictionaryCreateMutable(allocator: Pointer?, capacity: Long, keys: Pointer, values: Pointer): Pointer?
        fun CFDictionarySetValue(dictionary: Pointer, key: Pointer, value: Pointer)
        fun CFStringCreateWithCString(allocator: Pointer?, value: String, encoding: Int): Pointer?
        fun CFDataCreate(allocator: Pointer?, bytes: ByteArray, length: Long): Pointer?
        fun CFDataGetLength(data: Pointer): Long
        fun CFDataGetBytePtr(data: Pointer): Pointer
        fun CFArrayCreate(allocator: Pointer?, values: Pointer, count: Long, callbacks: Pointer): Pointer?
        fun CFRelease(value: Pointer)
    }
    internal interface Security : Library {
        fun SecItemAdd(attributes: Pointer, result: PointerByReference?): Int
        fun SecItemCopyMatching(query: Pointer, result: PointerByReference): Int
        fun SecItemUpdate(query: Pointer, attributes: Pointer): Int
        fun SecItemDelete(query: Pointer): Int
        fun SecKeychainCreate(path: String, passwordLength: Int, password: ByteArray, prompt: Byte, access: Pointer?, result: PointerByReference): Int
        fun SecKeychainDelete(keychain: Pointer): Int
    }
    private companion object {
        const val OK = 0
        const val NOT_FOUND = -25300
        const val DUPLICATE = -25299
        const val UTF8 = 0x08000100
        const val MAX_BYTES = 131_072
    }
}

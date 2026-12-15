package app.assister.core.auth

/** Публичные параметры клиента Supabase; секретные и service-role ключи здесь не используются. */
object AssisterAuthConfig {
    val configured: Boolean get() = PROJECT_URL.isNotBlank() && PUBLISHABLE_KEY.isNotBlank()
    const val PROJECT_URL = "https://kfypwcxtlcydqnyvdxvk.supabase.co"
    const val PUBLISHABLE_KEY = "sb_publishable_QcKVbyAIOe7vXdwB1E5hEg_QCk8X9Lo"
}

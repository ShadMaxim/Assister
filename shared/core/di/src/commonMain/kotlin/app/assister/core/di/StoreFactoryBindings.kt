package app.assister.core.di

import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** Общая фабрика MVIKotlin Store. Логирование и time travel добавляются здесь, когда понадобятся. */
@BindingContainer
@ContributesTo(AppScope::class)
object StoreFactoryBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun storeFactory(): StoreFactory = DefaultStoreFactory()
}

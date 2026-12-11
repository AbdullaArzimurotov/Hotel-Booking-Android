package ru.arzimurotov.hotel.aura

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels

/** Точка входа Android. Создаёт модель экрана один раз на время жизни Activity. */
class AuraActivity : ComponentActivity() {
    private val model: AuraViewModel by viewModels()

    /** Настраивает системные панели и передаёт модель в корневой компонент Compose. */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        setContent { AuraApp(model) }
    }
}

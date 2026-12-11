/*
 * Copyright 2023 Google LLC.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.pay.button

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.wallet.button.ButtonConstants
import com.google.android.gms.wallet.button.ButtonOptions
import com.google.android.gms.wallet.button.PayButton as GmsPayButton
import java.util.WeakHashMap

private const val FULL_ALPHA = 1f
private const val HALF_ALPHA = 0.5f

private data class PayButtonConfig(
    val theme: ButtonTheme,
    val type: ButtonType,
    val radiusPixelValue: Int,
    val allowedPaymentMethods: String,
)

// Tracks the last successfully initialized configuration per GmsPayButton instance so recycled
// views skip redundant initialize() calls when their options have not changed.
// Accessed only on the Android UI thread from AndroidView callbacks.
private val initializedConfigs = WeakHashMap<GmsPayButton, PayButtonConfig>()

private fun GmsPayButton.initializeIfNeeded(
    config: PayButtonConfig,
    onError: (Throwable) -> Unit,
    onFailure: () -> Unit,
) {
    if (initializedConfigs[this] == config) {
        return
    }
    kotlin.runCatching {
        this.initialize(
            ButtonOptions.newBuilder()
                .setButtonTheme(config.theme.toAndroidValue())
                .setButtonType(config.type.toAndroidValue())
                .setCornerRadius(config.radiusPixelValue)
                .setAllowedPaymentMethods(config.allowedPaymentMethods)
                .build()
        )
    }.onSuccess {
        initializedConfigs[this] = config
    }.onFailure {
        initializedConfigs.remove(this)
        onError(it)
        onFailure()
    }
}

private fun ButtonTheme.toAndroidValue(): Int = when (this) {
    ButtonTheme.Dark -> ButtonConstants.ButtonTheme.DARK
    ButtonTheme.Light -> ButtonConstants.ButtonTheme.LIGHT
}

private fun ButtonType.toAndroidValue(): Int = when (this) {
    ButtonType.Book -> ButtonConstants.ButtonType.BOOK
    ButtonType.Buy -> ButtonConstants.ButtonType.BUY
    ButtonType.Checkout -> ButtonConstants.ButtonType.CHECKOUT
    ButtonType.Donate -> ButtonConstants.ButtonType.DONATE
    ButtonType.Order -> ButtonConstants.ButtonType.ORDER
    ButtonType.Pay -> ButtonConstants.ButtonType.PAY
    ButtonType.Plain -> ButtonConstants.ButtonType.PLAIN
    ButtonType.Subscribe -> ButtonConstants.ButtonType.SUBSCRIBE
    ButtonType.PIX -> ButtonConstants.ButtonType.PIX
    ButtonType.EWALLET -> ButtonConstants.ButtonType.EWALLET
}

@Composable
actual fun PayButton(
    onClick: () -> Unit,
    allowedPaymentMethods: String,
    modifier: Modifier,
    theme: ButtonTheme,
    type: ButtonType,
    radius: Dp,
    enabled: Boolean,
    onError: (Throwable) -> Unit,
    fallbackUi: @Composable (() -> Unit)?,
) {
    val radiusPixelValue = with(LocalDensity.current) { radius.toPx().toInt() }
    val config = remember(theme, type, radiusPixelValue, allowedPaymentMethods) {
        PayButtonConfig(
            theme = theme,
            type = type,
            radiusPixelValue = radiusPixelValue,
            allowedPaymentMethods = allowedPaymentMethods,
        )
    }
    var showFallback by remember(config) { mutableStateOf(false) }

    if (!showFallback) {
        AndroidView(
            modifier = modifier.defaultMinSize(minHeight = 48.dp),
            factory = { context ->
                GmsPayButton(context).apply {
                    initializeIfNeeded(
                        config = config,
                        onError = onError,
                        onFailure = { showFallback = true },
                    )
                }
            },
            onReset = { button ->
                button.setOnClickListener(null)
            },
            onRelease = { button ->
                button.setOnClickListener(null)
                initializedConfigs.remove(button)
            },
            update = { button ->
                if (!showFallback) {
                    button.initializeIfNeeded(
                        config = config,
                        onError = onError,
                        onFailure = { showFallback = true },
                    )
                }
                if (!showFallback) {
                    button.apply {
                        alpha = if (enabled) FULL_ALPHA else HALF_ALPHA
                        isEnabled = enabled

                        if (enabled) {
                            setOnClickListener { onClick() }
                        } else {
                            setOnClickListener(null)
                        }
                    }
                }
            }
        )
    } else {
        fallbackUi?.invoke()
    }
}

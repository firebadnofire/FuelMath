package org.archuser.fuelmath

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource

@Composable
fun FuelMathComposeTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) {
        darkColorScheme(
            primary = colorResource(R.color.fuel_primary),
            onPrimary = Color.White,
            primaryContainer = colorResource(R.color.fuel_primary_light),
            onPrimaryContainer = colorResource(R.color.fuel_primary_dark),
            secondary = colorResource(R.color.fuel_secondary),
            onSecondary = Color.White,
            secondaryContainer = colorResource(R.color.fuel_secondary_light),
            onSecondaryContainer = colorResource(R.color.fuel_secondary_dark),
            surface = colorResource(R.color.app_background),
            onSurface = colorResource(R.color.text_primary),
            surfaceVariant = colorResource(R.color.surface_card),
            onSurfaceVariant = colorResource(R.color.text_secondary),
            outline = colorResource(R.color.chart_axis),
            outlineVariant = colorResource(R.color.chart_grid),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
        )
    } else {
        lightColorScheme(
            primary = colorResource(R.color.fuel_primary),
            onPrimary = Color.White,
            primaryContainer = colorResource(R.color.fuel_primary_light),
            onPrimaryContainer = colorResource(R.color.fuel_primary_dark),
            secondary = colorResource(R.color.fuel_secondary),
            onSecondary = Color.White,
            secondaryContainer = colorResource(R.color.fuel_secondary_light),
            onSecondaryContainer = colorResource(R.color.fuel_secondary_dark),
            surface = colorResource(R.color.app_background),
            onSurface = colorResource(R.color.text_primary),
            surfaceVariant = colorResource(R.color.surface_card),
            onSurfaceVariant = colorResource(R.color.text_secondary),
            outline = colorResource(R.color.chart_axis),
            outlineVariant = colorResource(R.color.chart_grid),
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
        )
    }

    MaterialTheme(
        colorScheme = scheme,
        typography = Typography(),
        content = content,
    )
}

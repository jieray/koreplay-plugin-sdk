package com.github.tvbox.osc.mobile.ext.gallery

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.mobile.extension.ExtensionPage
import com.github.tvbox.osc.mobile.extension.ExtensionRegistry
import com.github.tvbox.osc.mobile.extension.LocalExtensionNavigator
import com.github.tvbox.osc.mobile.extension.MobileExtension
import com.github.tvbox.osc.mobile.extension.NavTab
import com.github.tvbox.osc.mobile.extension.SettingsEntry

class PluginEntry : MobileExtension {
    override fun register(registry: ExtensionRegistry) {
        // 只登记入口；目录扫描、网页抓取都发生在页面里。
        registry.page(ExtensionPage(id = SETTINGS_PAGE, wallpaper = false) { onBack ->
            GallerySettingsScreen(onBack)
        })
        registry.settingsEntry(SettingsEntry(
            id = "gallery.settings",
            group = "其他",
            title = "图库",
            icon = Icons.Rounded.PhotoLibrary,
            iconColor = Color(0xFF34C759),
            order = 26,
            value = { "本地目录与网页图片" },
            onClick = { navigator -> navigator.openPage(SETTINGS_PAGE) },
        ))
        registry.navTab(NavTab(
            id = "gallery.tab",
            label = "图库",
            icon = Icons.Rounded.PhotoLibrary,
            activeIcon = Icons.Rounded.PhotoLibrary,
            order = 70,
        ) { inset ->
            val navigator = LocalExtensionNavigator.current
            GalleryScreen(inset) { navigator.openPage(SETTINGS_PAGE) }
        })
    }

    private companion object {
        const val SETTINGS_PAGE = "gallery.settings.page"
    }
}

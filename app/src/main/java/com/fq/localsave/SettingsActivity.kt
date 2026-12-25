package com.fq.localsave

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/**
 * 模块 app 的设置页（miuix 组件库）。
 *
 * 按约定：所有配置项都在模块 app 里改；番茄内被 hook 的下载界面只保留一个「导出」入口，
 * 点击后直接用当前配置导出（不再弹面板）。
 */
class SettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dark = isSystemInDarkTheme()
            MiuixTheme(colors = if (dark) darkColorScheme() else lightColorScheme()) {
                SettingsScreen(this)
            }
        }
    }
}

@Composable
fun SettingsScreen(act: SettingsActivity) {
    var cfg by remember { mutableStateOf(Settings.read(act)) }
    var saved by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("番茄本地下载", fontSize = 26.sp)
        Spacer(Modifier.height(4.dp))
        Text("设置", fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))

        SmallTitle("导出方式")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        text = if (cfg.mode == 0) "● 读缓存" else "读缓存",
                        onClick = { cfg = cfg.copy(mode = 0) }
                    )
                    TextButton(
                        text = if (cfg.mode == 1) "● 重新解密" else "重新解密",
                        onClick = { cfg = cfg.copy(mode = 1) }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (cfg.mode == 0)
                        "直接读宿主已下载的章节内容，不重新解密"
                    else
                        "用宿主自己的解密例程重新解密一次（仍不联网）",
                    fontSize = 12.sp
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        SmallTitle("自动保存静默判定（秒）")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val presets = listOf(3, 6, 10, 15, 30)
                    presets.forEach { s ->
                        TextButton(
                            text = if (cfg.idle == s) "● $s" else "$s",
                            onClick = { cfg = cfg.copy(idle = s) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("下载停止后等 ${cfg.idle} 秒才自动保存", fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(12.dp))
        SmallTitle("导出内容")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("导出 HTML（每章一个文件）")
                    Switch(checked = cfg.html, onCheckedChange = { cfg = cfg.copy(html = it) })
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("导出插图")
                    Switch(checked = cfg.images, onCheckedChange = { cfg = cfg.copy(images = it) })
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("自动保存")
                    Switch(checked = cfg.auto, onCheckedChange = { cfg = cfg.copy(auto = it) })
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        Button(
            onClick = {
                Settings.write(act, cfg)
                saved = true
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("保存设置") }

        if (saved) {
            Spacer(Modifier.height(8.dp))
            Text("已保存 ✓", fontSize = 12.sp)
        }

        Spacer(Modifier.height(10.dp))
        Text(
            "在番茄「我的下载 → 每本书的管理」里会出现「导出」按钮，点它就用上面的设置直接导出。",
            fontSize = 12.sp
        )
    }
}

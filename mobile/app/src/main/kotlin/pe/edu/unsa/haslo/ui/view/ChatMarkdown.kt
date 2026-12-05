package pe.edu.unsa.haslo.ui.view

import android.widget.TextView
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.core.MarkwonTheme
import io.noties.markwon.html.HtmlPlugin
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.ext.tables.TablePlugin
import pe.edu.unsa.haslo.ui.theme.LocalHasloColors

/** Texto nativo seleccionable, con Markdown y código separado del cuerpo de la respuesta. */
@Composable
fun ChatMarkdown(text: String, modifier: Modifier = Modifier) {
    val colors = LocalHasloColors.current
    val clipboard = LocalClipboardManager.current
    val blocks = remember(text) {
        val result = mutableListOf<Triple<Boolean, String, String>>()
        val fences = Regex("(?ms)^```([^\\n]*)\\n(.*?)^```[ \\t]*$")
        var position = 0
        for (match in fences.findAll(text)) {
            if (match.range.first > position) result += Triple(false, "", text.substring(position, match.range.first))
            result += Triple(true, match.groupValues[1].trim(), match.groupValues[2].trimEnd('\n'))
            position = match.range.last + 1
        }
        if (position < text.length) result += Triple(false, "", text.substring(position))
        result
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((code, language, content) in blocks) {
            if (code) {
                Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp), color = colors.surfaceElevated, border = BorderStroke(1.dp, colors.border)) {
                    Column(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(start = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(language.ifBlank { "Código" }, style = MaterialTheme.typography.labelSmall, color = colors.textMuted, modifier = Modifier.padding(top = 14.dp))
                            TextButton(onClick = { clipboard.setText(AnnotatedString(content)) }) { Text("Copiar") }
                        }
                        SelectionContainer { Text(content, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = colors.textPrimary,
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp)) }
                    }
                }
            } else {
                AndroidView(modifier = Modifier.fillMaxWidth(), factory = { context -> TextView(context).apply { textSize = 16f; includeFontPadding = false; setTextIsSelectable(true); setLineSpacing(3f, 1.12f) } }, update = { view ->
                    view.setTextColor(colors.textPrimary.toArgb())
                    val renderer = Markwon.builder(view.context)
                        .usePlugin(HtmlPlugin.create())
                        .usePlugin(StrikethroughPlugin.create())
                        .usePlugin(TablePlugin.create(view.context))
                        .usePlugin(object : AbstractMarkwonPlugin() {
                            override fun configureTheme(builder: MarkwonTheme.Builder) { builder.codeTextColor(colors.textPrimary.toArgb()).codeBackgroundColor(colors.surfaceElevated.toArgb()).linkColor(colors.glowColor.toArgb()) }
                            override fun configureConfiguration(builder: MarkwonConfiguration.Builder) {
                                builder.linkResolver { v, link ->
                                    val uri = Uri.parse(link)
                                    if (uri.scheme in listOf("https", "http")) runCatching { v.context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                }
                            }
                        })
                        .build()
                    renderer.setMarkdown(view, content.replace(Regex("!\\[[^]]*]\\([^)]*\\)"), ""))
                })
            }
        }
    }
}

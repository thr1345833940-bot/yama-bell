package org.yamabell.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

class WidgetConfigActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val manager = AppWidgetManager.getInstance(this)
        val provider = manager.getAppWidgetInfo(id)?.provider
        if (provider != ComponentName(this, BellWidget::class.java)) {
            finish()
            return
        }
        setResult(RESULT_CANCELED)
        enableEdgeToEdge()
        setContent {
            var mask by remember { mutableIntStateOf(WidgetPreferences.toneMask(this, id) and ((1 shl Tone.entries.size) - 1)) }
            YamaTheme(isSystemInDarkTheme()) {
                Surface {
                    Column(Modifier.fillMaxWidth().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionLabel(R.string.widget_settings)
                        Text(stringResource(R.string.widget_favorites))
                        for (tone in Tone.entries) {
                            val bit = 1 shl tone.ordinal
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(mask and bit != 0, onCheckedChange = { mask = mask xor bit })
                                Text(stringResource(tone.title))
                            }
                        }
                        Button(enabled = mask != 0, onClick = {
                            WidgetPreferences.save(this@WidgetConfigActivity, id, mask)
                            Control.refresh()
                            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                            finish()
                        }) { Text(stringResource(R.string.save)) }
                    }
                }
            }
        }
    }
}

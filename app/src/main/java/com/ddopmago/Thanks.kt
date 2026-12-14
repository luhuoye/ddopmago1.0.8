package com.ddopmago

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 第二个启动页「致谢」：左 彝文，中 中文，右 英文；名单在下面正中，黑色。显示 1.5 秒，不参与界面翻译 */
private val NAMES = listOf(
    "孤山梅隐", "民族出版社", "世界图书出版有限公司", "四川省甘洛县彝族文化学会", "四川省彝文考试信息",
    "思尔教育", "彝学堂", "彝学研究网", "云南出版集团公司", "竹城的梦"
)

@Composable
fun ThanksScreen(onDone: () -> Unit) {
    LaunchedEffect(Unit) { Handler(Looper.getMainLooper()).postDelayed({ onDone() }, 1500) }
    Column(
        Modifier.fillMaxSize().background(Color.White)
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { onDone() }
            .padding(horizontal = 20.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { YiText("ꈀꎬꀕ", 28.sp, Color.Black) }
            androidx.compose.material3.Text("致谢", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.Black, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            androidx.compose.material3.Text("Acknowledgements", fontSize = 15.sp, color = Color.Black, textAlign = TextAlign.End, modifier = Modifier.weight(1.3f))
        }
        Spacer(Modifier.height(36.dp))
        NAMES.forEach {
            androidx.compose.material3.Text(it, fontSize = 20.sp, color = Color.Black, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp))
        }
    }
}

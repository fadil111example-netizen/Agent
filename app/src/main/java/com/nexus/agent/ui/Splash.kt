package com.nexus.agent.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Splash hanya diputar sekali per proses (bukan saat rotasi / kembali dari chat). */
object SplashGate {
    var done: Boolean = false
}

private val SplashBg = Color(0xFF080912)

/**
 * Splash screen animasi: logo berputar dengan cahaya aksen, nama aplikasi, dan bar progres.
 * Seluruh animasi dibaca di fase draw (graphicsLayer) sehingga tidak memicu rekomposisi.
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scale = remember { Animatable(0.55f) }
    val intro = remember { Animatable(0f) }
    val progress = remember { Animatable(0f) }
    var status by remember { mutableStateOf("Memuat data…") }

    LaunchedEffect(Unit) {
        coroutineScope {
            launch { scale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow)) }
            launch { intro.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
            launch { progress.animateTo(1f, tween(1500, easing = LinearEasing)) }
            launch {
                delay(550)
                status = "Menyiapkan agen…"
                delay(600)
                status = "Siap digunakan"
            }
        }
        delay(120)
        onFinished()
    }

    val inf = rememberInfiniteTransition(label = "splash")
    val spin = inf.animateFloat(0f, 360f, infiniteRepeatable(tween(4800, easing = LinearEasing)), label = "spin")
    val breathe = inf.animateFloat(0.85f, 1.1f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "breathe")

    val glowA = cs.primary
    val glowB = cs.secondary

    Box(
        Modifier
            .fillMaxSize()
            .background(SplashBg)
            .drawBehind {
                drawCircle(
                    Brush.radialGradient(
                        listOf(glowA.copy(alpha = 0.34f), Color.Transparent),
                        center = Offset(size.width * 0.15f, size.height * 0.12f),
                        radius = size.minDimension * 0.95f,
                    ),
                    radius = size.minDimension * 0.95f,
                    center = Offset(size.width * 0.15f, size.height * 0.12f),
                )
                drawCircle(
                    Brush.radialGradient(
                        listOf(glowB.copy(alpha = 0.26f), Color.Transparent),
                        center = Offset(size.width * 0.9f, size.height * 0.88f),
                        radius = size.minDimension * 0.9f,
                    ),
                    radius = size.minDimension * 0.9f,
                    center = Offset(size.width * 0.9f, size.height * 0.88f),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(150.dp)
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                        alpha = intro.value
                    },
                contentAlignment = Alignment.Center,
            ) {
                // Cahaya berdenyut di belakang logo.
                Box(
                    Modifier
                        .size(150.dp)
                        .graphicsLayer {
                            scaleX = breathe.value
                            scaleY = breathe.value
                        }
                        .background(
                            Brush.radialGradient(listOf(glowA.copy(alpha = 0.45f), Color.Transparent)),
                            CircleShape,
                        ),
                )
                // Cincin gradasi berputar.
                Box(
                    Modifier
                        .size(118.dp)
                        .graphicsLayer { rotationZ = spin.value }
                        .background(
                            Brush.sweepGradient(
                                listOf(Color.Transparent, glowA, glowB, Color.Transparent),
                            ),
                            CircleShape,
                        ),
                )
                Box(
                    Modifier
                        .size(110.dp)
                        .clip(CircleShape)
                        .background(SplashBg),
                )
                Box(
                    Modifier
                        .size(88.dp)
                        .clip(RoundedCornerShape(30.dp))
                        .background(Brush.linearGradient(listOf(glowA, cs.tertiary, glowB))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(46.dp))
                }
            }
            Spacer(Modifier.height(26.dp))
            Column(
                Modifier.graphicsLayer {
                    alpha = intro.value
                    translationY = (1f - intro.value) * 36f
                },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "Nexus Agent",
                    color = Color.White,
                    fontSize = 31.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                )
                Text(
                    "Agen AI · Provider · MCP · Skill",
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 44.dp)
                .graphicsLayer { alpha = intro.value },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .width(150.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.12f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .graphicsLayer {
                            scaleX = progress.value
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                        }
                        .clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(listOf(glowA, glowB))),
                )
            }
            Text(status, color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp)
        }
    }
}

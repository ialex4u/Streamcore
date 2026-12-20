package com.streamcore.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.streamcore.app.ui.theme.GlassSurface
import com.streamcore.app.ui.theme.OledBackground
import com.streamcore.app.ui.theme.PrimaryAccent
import com.streamcore.app.ui.theme.TextPrimary
import com.streamcore.app.ui.theme.TextSecondary

@Composable
fun MeScreen(
    onOpenSettings: () -> Unit = {},
    onOpenExtensions: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBackground)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .background(GlassSurface, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                IconLike()
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = "Guest User",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Sign in to sync your list",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Button(
                onClick = onOpenSettings,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryAccent,
                    contentColor = Color(0xFF101117),
                ),
                shape = RoundedCornerShape(20.dp),
            ) {
                Text(text = "Sign In / Upgrade")
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Continue Watching",
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(4) { index ->
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .height(72.dp)
                        .background(GlassSurface, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "Item ${index + 1}", color = TextSecondary)
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "My List",
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Your saved titles will appear here.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )

        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = onOpenSettings,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = GlassSurface,
                contentColor = TextPrimary,
            ),
            shape = RoundedCornerShape(14.dp),
        ) {
            Text(text = "Settings")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = onOpenExtensions,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = GlassSurface,
                contentColor = TextPrimary,
            ),
            shape = RoundedCornerShape(14.dp),
        ) {
            Text(text = "Sources (Advanced)")
        }
    }
}

@Composable
private fun IconLike() {
    IconLikeIcon()
}

@Composable
private fun IconLikeIcon() {
    androidx.compose.material3.Icon(
        imageVector = Icons.Default.Person,
        contentDescription = null,
        tint = TextSecondary,
        modifier = Modifier.size(32.dp),
    )
}

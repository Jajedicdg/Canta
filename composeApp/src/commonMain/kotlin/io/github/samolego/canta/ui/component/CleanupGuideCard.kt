package io.github.samolego.canta.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.samolego.canta.generated.resources.Res
import io.github.samolego.canta.generated.resources.cleanup_guide_recommendations_description
import io.github.samolego.canta.generated.resources.cleanup_guide_recommendations_title
import io.github.samolego.canta.generated.resources.cleanup_guide_start_description
import io.github.samolego.canta.generated.resources.cleanup_guide_start_title
import io.github.samolego.canta.generated.resources.show_recommended_apps
import org.jetbrains.compose.resources.stringResource

@Composable
fun CleanupGuideCard(
    recommendationsSelected: Boolean,
    canShowRecommended: Boolean = true,
    onShowRecommended: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(
                    if (recommendationsSelected) {
                        Res.string.cleanup_guide_recommendations_title
                    } else {
                        Res.string.cleanup_guide_start_title
                    }
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(
                    if (recommendationsSelected) {
                        Res.string.cleanup_guide_recommendations_description
                    } else {
                        Res.string.cleanup_guide_start_description
                    }
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!recommendationsSelected) {
                Button(
                    onClick = onShowRecommended,
                    enabled = canShowRecommended,
                ) {
                    Text(stringResource(Res.string.show_recommended_apps))
                }
            }
        }
    }
}

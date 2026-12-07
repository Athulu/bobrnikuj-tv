package pl.bobrnikuj.tv.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import pl.bobrnikuj.tv.R
import pl.bobrnikuj.tv.ui.theme.BobrBackground

/** Branded placeholder while stored/config credentials are being checked. */
@Composable
fun SplashScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BobrBackground),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.logo_beaver),
            contentDescription = null,
            modifier = Modifier
                .size(148.dp)
                .clip(RoundedCornerShape(28.dp)),
        )
    }
}

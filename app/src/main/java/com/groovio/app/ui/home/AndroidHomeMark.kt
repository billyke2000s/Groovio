package com.groovio.app.ui.home
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.groovio.app.R
@Composable
internal fun GroovioHomeMark(modifier: Modifier) = Image(painterResource(R.drawable.groovio_mark),"Groovio",modifier)

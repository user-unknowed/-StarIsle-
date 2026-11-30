package com.starisle.student.ui.screens

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation.NavController
import com.starisle.student.theme.StarNightBlue

/**
 * 我的 Tab：TopAppBar「我的」+ [ProfileContent]。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileTabScreen(navController: NavController?) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("我的") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = StarNightBlue,
                    titleContentColor = Color.White,
                ),
            )
        },
    ) { padding ->
        ProfileContent(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            navController = navController,
        )
    }
}

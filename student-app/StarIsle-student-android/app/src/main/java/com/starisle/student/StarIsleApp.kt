package com.starisle.student

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.starisle.student.ui.compliance.LegalTextScreen
import com.starisle.student.ui.screens.AiToolsScreen
import com.starisle.student.ui.screens.AssessmentDetailScreen
import com.starisle.student.ui.screens.CreatePostScreen
import com.starisle.student.ui.screens.ExploreScreen
import com.starisle.student.ui.screens.KnowledgeDetailScreen
import com.starisle.student.ui.screens.MainScaffold
import com.starisle.student.ui.screens.PostDetailScreen
import com.starisle.student.ui.screens.SplashScreen
import com.starisle.student.ui.screens.SupportScreen

/**
 * 应用根 Composable（对应 Dart src/app.dart 的 StarIsleApp）。
 *
 * 路由表：
 * - splash → main（4 Tab 底部导航主骨架）
 * - explore / ai-tools（放松冥想等二级页）
 * - knowledge-detail/{docId}?title= / assessment-detail/{assessmentId}
 * - post-detail/{postId} / create-post
 */
@Composable
fun StarIsleApp() {
    val navController = rememberNavController()
    Surface(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = "splash",
        ) {
            composable("splash") {
                SplashScreen(
                    onNavigateHome = {
                        navController.navigate("main") {
                            popUpTo("splash") { inclusive = true }
                        }
                    },
                    onOpenLegal = { type -> navController.navigate("legal/$type") },
                )
            }
            composable("main") { MainScaffold(navController) }
            composable("explore") { ExploreScreen(navController) }
            composable("ai-tools") { AiToolsScreen(navController) }

            composable(
                route = "legal/{type}",
                arguments = listOf(navArgument("type") { type = NavType.StringType }),
            ) { entry ->
                LegalTextScreen(
                    type = entry.arguments?.getString("type").orEmpty(),
                    onBack = { navController.popBackStack() },
                )
            }

            composable(
                route = "knowledge-detail/{docId}?title={title}",
                arguments = listOf(
                    navArgument("docId") { type = NavType.StringType },
                    navArgument("title") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) { entry ->
                KnowledgeDetailScreen(
                    docId = entry.arguments?.getString("docId").orEmpty(),
                    title = entry.arguments?.getString("title").orEmpty(),
                    navController = navController,
                )
            }

            composable(
                route = "assessment-detail/{assessmentId}",
                arguments = listOf(navArgument("assessmentId") { type = NavType.StringType }),
            ) { entry ->
                AssessmentDetailScreen(
                    assessmentId = entry.arguments?.getString("assessmentId").orEmpty(),
                    navController = navController,
                )
            }

            composable(
                route = "post-detail/{postId}",
                arguments = listOf(navArgument("postId") { type = NavType.StringType }),
            ) { entry ->
                PostDetailScreen(
                    postId = entry.arguments?.getString("postId").orEmpty(),
                    navController = navController,
                )
            }

            composable("create-post") { CreatePostScreen(navController = navController) }
            composable("support") { SupportScreen(navController = navController) }
        }
    }
}

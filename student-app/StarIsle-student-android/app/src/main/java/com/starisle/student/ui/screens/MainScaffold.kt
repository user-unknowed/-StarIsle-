package com.starisle.student.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController

/** 底部导航选中色（PRD） */
val NavSelectedColor = Color(0xFF6C8CD5)

/** 底部导航未选中色（PRD） */
val NavUnselectedColor = Color(0xFF9E9E9E)

private enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    AI_CHAT("AI陪聊", Icons.Filled.Chat, Icons.Outlined.Chat),
    KNOWLEDGE("知识库", Icons.Filled.MenuBook, Icons.Outlined.MenuBook),
    COMMUNITY("树人互助", Icons.Filled.Groups, Icons.Outlined.Groups),
    PROFILE("我的", Icons.Filled.Person, Icons.Outlined.Person),
}

/**
 * 主骨架：4 Tab 底部导航（白底、选中 #6C8CD5、未选中 #9E9E9E）。
 *
 * 用 [rememberSaveableStateHolder] 保活各 Tab 的滚动/输入状态，等价 PRD 的 IndexedStack。
 */
@Composable
fun MainScaffold(navController: NavController) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val stateHolder = rememberSaveableStateHolder()
    val tabs = MainTab.values()

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = Color.White,
                tonalElevation = 0.dp,
            ) {
                tabs.forEachIndexed { index, tab ->
                    val isSelected = selected == index
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { selected = index },
                        icon = {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                            )
                        },
                        label = { Text(tab.label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = NavSelectedColor,
                            selectedTextColor = NavSelectedColor,
                            indicatorColor = NavSelectedColor.copy(alpha = 0.12f),
                            unselectedIconColor = NavUnselectedColor,
                            unselectedTextColor = NavUnselectedColor,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            stateHolder.SaveableStateProvider(selected) {
                when (selected) {
                    0 -> AiChatTab(navController)
                    1 -> KnowledgeTabScreen(navController)
                    2 -> CommunityTabScreen(navController)
                    else -> ProfileTabScreen(navController)
                }
            }
        }
    }
}

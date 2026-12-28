package com.ptichka.client.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ptichka.client.model.AppTab

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveFloatingNavBar(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    onComposeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 14.dp, start = 16.dp, end = 16.dp)
    ) {
        HorizontalFloatingToolbar(
            expanded = true,
            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
            content = {
                NavToolbarIcon(
                    selected = selectedTab == AppTab.HOME,
                    icon = Icons.Rounded.Home,
                    contentDescription = "Home timeline",
                    onClick = { onSelectTab(AppTab.HOME) }
                )
                NavToolbarIcon(
                    selected = selectedTab == AppTab.SEARCH,
                    icon = Icons.Rounded.Search,
                    contentDescription = "Search X",
                    onClick = { onSelectTab(AppTab.SEARCH) }
                )
                NavToolbarIcon(
                    selected = selectedTab == AppTab.MY_PAGE,
                    icon = Icons.Rounded.Person,
                    contentDescription = "My Page",
                    onClick = { onSelectTab(AppTab.MY_PAGE) }
                )
                NavToolbarIcon(
                    selected = selectedTab == AppTab.WEB_BACKEND,
                    icon = Icons.Rounded.Public,
                    contentDescription = "X Web Backend",
                    onClick = { onSelectTab(AppTab.WEB_BACKEND) }
                )
            }
        )

        Spacer(Modifier.width(12.dp))

        FloatingActionButton(
            onClick = onComposeClick,
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            shape = MaterialTheme.shapes.large
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "New post"
            )
        }
    }
}

@Composable
private fun NavToolbarIcon(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    val colors = if (selected) {
        IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary
        )
    } else {
        IconButtonDefaults.iconButtonColors(
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }

    IconButton(
        onClick = onClick,
        colors = colors
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription
        )
    }
}

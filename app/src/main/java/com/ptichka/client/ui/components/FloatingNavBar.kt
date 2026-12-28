package com.ptichka.client.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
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
import com.ptichka.client.ui.i18n.LocalAppStrings

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveFloatingNavBar(
    selectedTab: AppTab,
    useExternalBrowser: Boolean,
    onSelectTab: (AppTab) -> Unit,
    onComposeClick: () -> Unit,
    onOpenXWebClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 14.dp, start = 12.dp, end = 12.dp)
    ) {
        HorizontalFloatingToolbar(
            expanded = true,
            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
            content = {
                NavToolbarIcon(
                    selected = selectedTab == AppTab.HOME,
                    icon = Icons.Rounded.Home,
                    contentDescription = s.navHome,
                    onClick = { onSelectTab(AppTab.HOME) }
                )
                NavToolbarIcon(
                    selected = selectedTab == AppTab.SEARCH,
                    icon = Icons.Rounded.Search,
                    contentDescription = s.navSearch,
                    onClick = { onSelectTab(AppTab.SEARCH) }
                )
                NavToolbarIcon(
                    selected = selectedTab == AppTab.MY_PAGE,
                    icon = Icons.Rounded.Person,
                    contentDescription = s.navMyPage,
                    onClick = { onSelectTab(AppTab.MY_PAGE) }
                )
            }
        )

        Spacer(Modifier.width(10.dp))

        FloatingActionButton(
            onClick = onComposeClick,
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.size(56.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = s.navNewPost
            )
        }

        Spacer(Modifier.width(10.dp))

        FloatingActionButton(
            onClick = onOpenXWebClick,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shape = CircleShape,
            modifier = Modifier.size(56.dp)
        ) {
            Icon(
                imageVector = if (useExternalBrowser) Icons.AutoMirrored.Rounded.OpenInNew else Icons.Rounded.Public,
                contentDescription = s.navOpenXWeb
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

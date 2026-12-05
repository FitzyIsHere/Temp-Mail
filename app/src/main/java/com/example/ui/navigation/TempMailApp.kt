package com.example.ui.navigation

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.di.TempMailAppContainer
import com.example.domain.model.VerificationLink
import com.example.ui.screens.detail.EmailDetailScreen
import com.example.ui.screens.detail.EmailDetailViewModel
import com.example.ui.screens.home.HomeScreen
import com.example.ui.screens.home.HomeViewModel
import com.example.ui.screens.inbox.InboxScreen
import com.example.ui.screens.inbox.InboxViewModel
import com.example.ui.screens.mailboxes.MailboxManagementScreen
import com.example.ui.screens.mailboxes.MailboxManagementViewModel
import com.example.ui.theme.MidnightDimensions
import com.example.ui.theme.MidnightMotion
import com.example.ui.theme.MidnightRadius
import com.example.ui.theme.ThemePreference
import com.example.ui.theme.midnightColors
import com.example.ui.theme.reducedMotion
import com.example.ui.util.ClipboardHelper
import kotlinx.coroutines.launch

object NavRoutes {
  const val ROUTE_HOME = "home"
  const val ROUTE_INBOX = "inbox"
  const val ROUTE_MAILBOXES = "mailboxes"
  const val ROUTE_EMAIL_DETAIL = "email_detail/{emailId}"

  fun emailDetail(emailId: String): String = "email_detail/$emailId"
}

private data class TopLevelDestination(
  val route: String,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

private val topLevelDestinations =
  listOf(
    TopLevelDestination(
      route = NavRoutes.ROUTE_HOME,
      labelRes = R.string.nav_home,
      selectedIcon = Icons.Filled.Home,
      unselectedIcon = Icons.Outlined.Home,
      testTag = "nav_home",
    ),
    TopLevelDestination(
      route = NavRoutes.ROUTE_INBOX,
      labelRes = R.string.nav_inbox,
      selectedIcon = Icons.Filled.Inbox,
      unselectedIcon = Icons.Outlined.Inbox,
      testTag = "nav_inbox",
    ),
    TopLevelDestination(
      route = NavRoutes.ROUTE_MAILBOXES,
      labelRes = R.string.nav_mailboxes,
      selectedIcon = Icons.Filled.AlternateEmail,
      unselectedIcon = Icons.Outlined.AlternateEmail,
      testTag = "nav_mailboxes",
    ),
  )

@Composable
fun TempMailApp(
  container: TempMailAppContainer,
  themePreference: ThemePreference,
  onCycleTheme: () -> Unit,
) {
  val navController = rememberNavController()
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = MaterialTheme.midnightColors
  val reducedMotion = MaterialTheme.reducedMotion

  DisposableEffect(lifecycleOwner, container) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_START -> container.setAppForeground(true)
        Lifecycle.Event.ON_STOP -> container.setAppForeground(false)
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      container.setAppForeground(false)
    }
  }

  val homeViewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory(container))
  val inboxViewModel: InboxViewModel = viewModel(factory = InboxViewModel.Factory(container))
  val mailboxesViewModel: MailboxManagementViewModel =
    viewModel(factory = MailboxManagementViewModel.Factory(container))

  val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
  val inboxState by inboxViewModel.uiState.collectAsStateWithLifecycle()
  val mailboxesState by mailboxesViewModel.uiState.collectAsStateWithLifecycle()

  LaunchedEffect(homeViewModel) {
    homeViewModel.events.collect { msg -> snackbarHostState.showSnackbar(msg) }
  }
  LaunchedEffect(inboxViewModel) {
    inboxViewModel.events.collect { msg -> snackbarHostState.showSnackbar(msg) }
  }
  LaunchedEffect(mailboxesViewModel) {
    mailboxesViewModel.events.collect { msg -> snackbarHostState.showSnackbar(msg) }
  }

  val addressCopiedMsg = stringResource(R.string.email_copied)
  val otpCopiedMsg = stringResource(R.string.otp_copied)
  val bodyCopiedMsg = stringResource(R.string.detail_body_copied)

  fun copyText(text: String, feedback: String, isSensitive: Boolean = false) {
    ClipboardHelper.copyText(
      context = context,
      label = if (isSensitive) "TempMail OTP" else "TempMail Address",
      text = text,
      isSensitive = isSensitive,
    )
    scope.launch { snackbarHostState.showSnackbar(feedback) }
  }

  fun openValidatedExternalUrl(link: VerificationLink) {
    if (!link.isSafeToOpen || !link.url.startsWith("https://", ignoreCase = true)) {
      scope.launch { snackbarHostState.showSnackbar("Blocked unsafe URL") }
      return
    }
    try {
      val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link.url))
      context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
      scope.launch { snackbarHostState.showSnackbar("No browser available to open link") }
    }
  }

  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentDestination = navBackStackEntry?.destination
  val isTopLevel =
    topLevelDestinations.any { dest ->
      currentDestination?.hierarchy?.any { it.route == dest.route } == true
    }

  fun navigateTopLevel(route: String) {
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useNavRail = maxWidth >= 600.dp

    Scaffold(
      modifier = Modifier.fillMaxSize(),
      containerColor = colors.background,
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = {
        SnackbarHost(hostState = snackbarHostState) { data ->
          Snackbar(
            snackbarData = data,
            shape = RoundedCornerShape(MidnightRadius.input),
            containerColor = colors.surfaceMuted,
            contentColor = colors.primaryText,
            actionColor = colors.signalBlue,
          )
        }
      },
      bottomBar = {
        if (isTopLevel && !useNavRail) {
          Column {
            HorizontalDivider(thickness = MidnightDimensions.hairlineBorder, color = colors.divider)
            NavigationBar(
              containerColor = colors.surface,
              tonalElevation = 0.dp,
              windowInsets = WindowInsets.navigationBars,
              modifier = Modifier.heightIn(min = 68.dp),
            ) {
              topLevelDestinations.forEach { dest ->
                val selected =
                  currentDestination?.hierarchy?.any { it.route == dest.route } == true
                NavigationBarItem(
                  selected = selected,
                  onClick = { navigateTopLevel(dest.route) },
                  modifier = Modifier.testTag(dest.testTag),
                  colors =
                    NavigationBarItemDefaults.colors(
                      selectedIconColor = colors.signalBlue,
                      selectedTextColor = colors.primaryText,
                      indicatorColor = colors.signalBlueContainer,
                      unselectedIconColor = colors.secondaryText,
                      unselectedTextColor = colors.secondaryText,
                    ),
                  icon = {
                    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
                    if (dest.route == NavRoutes.ROUTE_INBOX && homeState.unreadCount > 0) {
                      BadgedBox(
                        badge = {
                          Badge(
                            containerColor = colors.accentOrange,
                            contentColor = Color.White,
                          ) {
                            Text("${homeState.unreadCount}")
                          }
                        },
                      ) {
                        Icon(icon, contentDescription = stringResource(dest.labelRes))
                      }
                    } else {
                      Icon(icon, contentDescription = stringResource(dest.labelRes))
                    }
                  },
                  label = {
                    Text(
                      text = stringResource(dest.labelRes),
                      style = MaterialTheme.typography.labelMedium,
                      maxLines = 1,
                    )
                  },
                )
              }
            }
          }
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (isTopLevel && useNavRail) {
          NavigationRail(
            containerColor = colors.surface,
            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
          ) {
            topLevelDestinations.forEach { dest ->
              val selected =
                currentDestination?.hierarchy?.any { it.route == dest.route } == true
              NavigationRailItem(
                selected = selected,
                onClick = { navigateTopLevel(dest.route) },
                modifier = Modifier.testTag(dest.testTag),
                colors =
                  NavigationRailItemDefaults.colors(
                    selectedIconColor = colors.signalBlue,
                    selectedTextColor = colors.primaryText,
                    indicatorColor = colors.signalBlueContainer,
                    unselectedIconColor = colors.secondaryText,
                    unselectedTextColor = colors.secondaryText,
                  ),
                icon = {
                  val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
                  if (dest.route == NavRoutes.ROUTE_INBOX && homeState.unreadCount > 0) {
                    BadgedBox(
                      badge = {
                        Badge(
                          containerColor = colors.accentOrange,
                          contentColor = Color.White,
                        ) {
                          Text("${homeState.unreadCount}")
                        }
                      },
                    ) {
                      Icon(icon, contentDescription = stringResource(dest.labelRes))
                    }
                  } else {
                    Icon(icon, contentDescription = stringResource(dest.labelRes))
                  }
                },
                label = {
                  Text(
                    text = stringResource(dest.labelRes),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                  )
                },
              )
            }
          }
          VerticalDivider(
            modifier = Modifier.fillMaxHeight(),
            thickness = MidnightDimensions.hairlineBorder,
            color = colors.divider,
          )
        }

        NavHost(
          navController = navController,
          startDestination = NavRoutes.ROUTE_HOME,
          modifier = Modifier.weight(1f).fillMaxSize(),
          enterTransition = {
            fadeIn(animationSpec = MidnightMotion.screenTransitionTween(reducedMotion))
          },
          exitTransition = {
            fadeOut(animationSpec = MidnightMotion.smallTransitionTween(reducedMotion))
          },
          popEnterTransition = {
            fadeIn(animationSpec = MidnightMotion.screenTransitionTween(reducedMotion))
          },
          popExitTransition = {
            fadeOut(animationSpec = MidnightMotion.smallTransitionTween(reducedMotion))
          },
        ) {
          composable(NavRoutes.ROUTE_HOME) {
            HomeScreen(
              uiState = homeState,
              themePreference = themePreference,
              onCycleTheme = onCycleTheme,
              onGenerateEmail = { homeViewModel.generateNewMailbox() },
              onCopyEmail = { address -> copyText(address, addressCopiedMsg) },
              onRefreshInbox = { homeViewModel.refreshInbox() },
              onRetryConnection = { homeViewModel.retryConnection() },
              onToggleAutoRefresh = { homeViewModel.toggleAutoRefresh() },
              onToggleNotifications = { enabled -> homeViewModel.setNotificationsEnabled(enabled) },
              onNotificationPermissionDenied = { msg -> homeViewModel.notifyPermissionDenied(msg) },
              onOpenInbox = { navigateTopLevel(NavRoutes.ROUTE_INBOX) },
              onOpenMailboxes = { navigateTopLevel(NavRoutes.ROUTE_MAILBOXES) },
              onSwitchProvider = { provider -> homeViewModel.switchProvider(provider) },
              onInjectMockScenario = { scenario -> homeViewModel.injectMockEmail(scenario) },
              onInjectCustomMock = { sender, addr, subj, body ->
                homeViewModel.injectCustomMockEmail(sender, addr, subj, body)
              },
            )
          }

          composable(NavRoutes.ROUTE_INBOX) {
            InboxScreen(
              uiState = inboxState,
              onEmailClick = { emailId ->
                navController.navigate(NavRoutes.emailDetail(emailId))
              },
              onCopyOtp = { otp -> copyText(otp, otpCopiedMsg, isSensitive = true) },
              onRequestDeleteMessage = { email -> inboxViewModel.requestDeleteMessage(email) },
              onConfirmDeleteMessage = { inboxViewModel.confirmDeleteMessage() },
              onDismissDeleteConfirmation = { inboxViewModel.dismissDeleteConfirmation() },
              onSearchQueryChange = { query -> inboxViewModel.onSearchQueryChange(query) },
              onFilterSelected = { filter -> inboxViewModel.onFilterSelected(filter) },
              onClearFilters = { inboxViewModel.clearFilters() },
              onRefreshInbox = { inboxViewModel.refreshInbox() },
              onSelectMailbox = { id -> inboxViewModel.selectMailbox(id) },
              onGenerateMailbox = { inboxViewModel.generateMailbox() },
              onInjectMockScenario = { scenario -> inboxViewModel.injectMockEmail(scenario) },
              onInjectCustomMock = { sender, addr, subj, body ->
                inboxViewModel.injectCustomMockEmail(sender, addr, subj, body)
              },
            )
          }

          composable(NavRoutes.ROUTE_MAILBOXES) {
            MailboxManagementScreen(
              uiState = mailboxesState,
              onGenerateMailbox = { mailboxesViewModel.generateMailbox() },
              onSelectMailbox = { id ->
                mailboxesViewModel.selectMailbox(id)
                navigateTopLevel(NavRoutes.ROUTE_INBOX)
              },
              onCopyAddress = { address -> copyText(address, addressCopiedMsg) },
              onSearchQueryChange = { query -> mailboxesViewModel.onSearchQueryChange(query) },
              onRequestDeleteMailbox = { id -> mailboxesViewModel.requestDeleteMailbox(id) },
              onConfirmDeleteMailbox = { mailboxesViewModel.confirmDeleteMailbox() },
              onDismissDeleteConfirmation = { mailboxesViewModel.dismissDeleteConfirmation() },
              onClearExpired = { mailboxesViewModel.clearExpiredMailboxes() },
            )
          }

          composable(
            route = NavRoutes.ROUTE_EMAIL_DETAIL,
            arguments = listOf(navArgument("emailId") { type = NavType.StringType }),
            enterTransition = {
              if (reducedMotion) {
                fadeIn(animationSpec = MidnightMotion.screenTransitionTween(true))
              } else {
                fadeIn(MidnightMotion.screenTransitionTween(false)) +
                  slideInHorizontally(MidnightMotion.screenTransitionTween(false)) { it / 16 }
              }
            },
            popExitTransition = {
              if (reducedMotion) {
                fadeOut(animationSpec = MidnightMotion.smallTransitionTween(true))
              } else {
                fadeOut(MidnightMotion.smallTransitionTween(false)) +
                  slideOutHorizontally(MidnightMotion.smallTransitionTween(false)) { it / 16 }
              }
            },
          ) { backStackEntry ->
            val emailId = backStackEntry.arguments?.getString("emailId").orEmpty()
            val detailViewModel: EmailDetailViewModel =
              viewModel(
                key = "detail_$emailId",
                factory = EmailDetailViewModel.Factory(emailId, container),
              )
            val detailState by detailViewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(detailViewModel) {
              detailViewModel.events.collect { msg -> snackbarHostState.showSnackbar(msg) }
            }

            EmailDetailScreen(
              uiState = detailState,
              themePreference = themePreference,
              onBack = { navController.popBackStack() },
              onRetryLoad = { detailViewModel.loadEmail() },
              onRequestDeleteMessage = { detailViewModel.requestDeleteMessage() },
              onConfirmDeleteMessage = {
                detailViewModel.deleteCurrentMessage { navController.popBackStack() }
              },
              onDismissDeleteConfirmation = { detailViewModel.dismissDeleteConfirmation() },
              onCopyOtp = { otp -> copyText(otp, otpCopiedMsg, isSensitive = true) },
              onCopyBody = { body -> copyText(body, bodyCopiedMsg, isSensitive = true) },
              onSelectContentMode = { mode -> detailViewModel.setContentMode(mode) },
              onRequestOpenLink = { link -> detailViewModel.requestOpenLink(link) },
              onRequestOpenRawUrl = { url -> detailViewModel.requestOpenRawUrlFromWebView(url) },
              onConfirmOpenLink = { link ->
                detailViewModel.dismissLinkConfirmation()
                openValidatedExternalUrl(link)
              },
              onDismissLinkConfirmation = { detailViewModel.dismissLinkConfirmation() },
              onDismissBlockedAlert = { detailViewModel.dismissBlockedLinkAlert() },
            )
          }
        }
      }
    }
  }
}

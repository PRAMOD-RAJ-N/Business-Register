package com.personal.businessbook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.personal.businessbook.ui.components.AppIcons
import com.personal.businessbook.ui.day.DayReportScreen
import com.personal.businessbook.ui.entry.EntryScreen
import com.personal.businessbook.ui.expenses.ExpenseEditScreen
import com.personal.businessbook.ui.expenses.ExpenseRegisterScreen
import com.personal.businessbook.ui.home.HomeScreen
import com.personal.businessbook.ui.month.MonthScreen
import com.personal.businessbook.ui.payments.PaymentEditScreen
import com.personal.businessbook.ui.payments.PaymentsScreen
import com.personal.businessbook.ui.settings.SettingsScreen
import java.time.LocalDate

private object Routes {
    const val HOME = "home"
    const val MONTH = "month"
    const val PAYMENTS = "payments"
    const val EXPENSES = "expenses"
    const val SETTINGS = "settings"
    const val DAY_REPORT = "day-report"
    const val ENTRY = "entry/{date}"
    fun entry(date: LocalDate) = "entry/${date.toEpochDay()}"
    const val PAYMENT = "payment/{id}"
    fun payment(id: Long) = "payment/$id"
    const val EXPENSE = "expense/{id}/{head}"

    /** [head] null = one-off "Other expense" (or an existing expense, whose head is loaded). */
    fun expense(id: Long, head: Long?) = "expense/$id/${head ?: -1}"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "Home", Icons.Filled.Home),
    Tab(Routes.MONTH, "Month", Icons.Filled.DateRange),
    Tab(Routes.PAYMENTS, "Payments", AppIcons.Payments),
    Tab(Routes.EXPENSES, "Expenses", AppIcons.Receipt),
    Tab(Routes.SETTINGS, "Settings", Icons.Filled.Settings),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppNav(onSwitchBusiness: () -> Unit) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showTabs = tabs.any { it.route == route }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (showTabs) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = { nav.switchTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label, maxLines = 1, softWrap = false) },
                            alwaysShowLabel = true,
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None },
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenDay = { nav.navigate(Routes.entry(it)) },
                    onSwitchBusiness = onSwitchBusiness,
                    onAddPayment = { nav.navigate(Routes.payment(0)) },
                    onAddExpense = { head -> nav.navigate(Routes.expense(0, head)) },
                )
            }
            composable(Routes.MONTH) {
                MonthScreen(
                    onOpenDay = { nav.navigate(Routes.entry(it)) },
                    onDayReport = { nav.navigate(Routes.DAY_REPORT) },
                )
            }
            composable(Routes.PAYMENTS) {
                PaymentsScreen(
                    onAddPayment = { nav.navigate(Routes.payment(0)) },
                    onOpenPayment = { nav.navigate(Routes.payment(it)) },
                )
            }
            composable(Routes.EXPENSES) {
                ExpenseRegisterScreen(
                    onAdd = { nav.navigate(Routes.expense(0, it)) },
                    onOpen = { nav.navigate(Routes.expense(it, null)) },
                )
            }
            composable(Routes.DAY_REPORT) {
                DayReportScreen(onBack = { nav.popBackStack() }, onOpenDay = { nav.navigate(Routes.entry(it)) })
            }
            composable(Routes.SETTINGS) {
                SettingsScreen()
            }
            composable(
                Routes.ENTRY,
                arguments = listOf(navArgument("date") { type = NavType.LongType }),
            ) {
                EntryScreen(onBack = { nav.popBackStack() })
            }
            composable(
                Routes.PAYMENT,
                arguments = listOf(navArgument("id") { type = NavType.LongType }),
            ) {
                PaymentEditScreen(onBack = { nav.popBackStack() })
            }
            composable(
                Routes.EXPENSE,
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType },
                    navArgument("head") { type = NavType.LongType },
                ),
            ) {
                ExpenseEditScreen(onBack = { nav.popBackStack() })
            }
        }
        // Back from any tab goes to the business list. Registered AFTER the NavHost so it takes priority
        // over the NavHost's own back callback (which would otherwise pop e.g. Month back to Home).
        BackHandler(enabled = showTabs, onBack = onSwitchBusiness)
    }
}

private fun NavHostController.switchTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

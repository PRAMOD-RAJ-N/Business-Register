package com.personal.businessbook.ui

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.personal.businessbook.AppContainer
import com.personal.businessbook.BusinessBookApp
import com.personal.businessbook.ui.entry.EntryViewModel
import com.personal.businessbook.ui.backup.BackupViewModel
import com.personal.businessbook.ui.businesses.BusinessListViewModel
import com.personal.businessbook.ui.settings.AppSettingsViewModel
import com.personal.businessbook.ui.expenses.ExpenseEditViewModel
import com.personal.businessbook.ui.expenses.ExpenseRegisterViewModel
import com.personal.businessbook.ui.month.MonthViewModel
import com.personal.businessbook.ui.payments.PaymentEditViewModel
import com.personal.businessbook.ui.payments.PaymentsViewModel
import com.personal.businessbook.ui.settings.SettingsViewModel

private fun CreationExtras.container(): AppContainer =
    (this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as BusinessBookApp).container

/** One factory for every screen's ViewModel. */
val AppViewModelFactory = viewModelFactory {
    initializer { BusinessListViewModel(container()) }
    initializer { BackupViewModel(container()) }
    initializer { AppSettingsViewModel(container()) }
    initializer { MonthViewModel(container()) }
    initializer { com.personal.businessbook.ui.day.DayReportViewModel(container()) }
    initializer { EntryViewModel(container(), createSavedStateHandle()) }
    initializer { SettingsViewModel(container()) }
    initializer { PaymentsViewModel(container()) }
    initializer { PaymentEditViewModel(container(), createSavedStateHandle()) }
    initializer { ExpenseRegisterViewModel(container()) }
    initializer { ExpenseEditViewModel(container(), createSavedStateHandle()) }
}

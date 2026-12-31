package com.negovia.app.ui.common

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.negovia.app.R
import com.negovia.app.domain.AppException
import com.negovia.app.domain.ErrorCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

class UiMessage(@param:StringRes val text: Int, val args: List<Any> = emptyList(), @param:StringRes val action: Int? = null, val onAction: (() -> Unit)? = null)

/** Avisos breves para cualquier pantalla; la Activity los muestra en un único snackbar. */
@Singleton
class Messages @Inject constructor() {
    private val channel = Channel<UiMessage>(Channel.BUFFERED)
    val flow = channel.receiveAsFlow()
    fun show(@StringRes text: Int, vararg args: Any) { channel.trySend(UiMessage(text, args.toList())) }
    fun show(message: UiMessage) { channel.trySend(message) }
    fun error(code: ErrorCode) = show(code.textRes)
}

abstract class BaseViewModel(protected val messages: Messages) : ViewModel() {
    protected fun launch(block: suspend CoroutineScope.() -> Unit): Job = viewModelScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppException) {
            messages.error(e.code)
        } catch (e: Exception) {
            messages.error(ErrorCode.UNKNOWN)
        }
    }
}

@get:StringRes
val ErrorCode.textRes: Int
    get() = when (this) {
        ErrorCode.CLIENT_REQUIRED -> R.string.err_client_required
        ErrorCode.LINES_REQUIRED -> R.string.err_lines_required
        ErrorCode.LINE_INCOMPLETE -> R.string.err_line_incomplete
        ErrorCode.TOTAL_ZERO -> R.string.err_total_zero
        ErrorCode.DUE_BEFORE_ISSUE -> R.string.err_due_before_issue
        ErrorCode.TAX_ID_REQUIRED -> R.string.err_tax_id_required
        ErrorCode.TAX_ID_REQUIRED_AMOUNT -> R.string.err_tax_id_required_amount
        ErrorCode.BUSINESS_TAX_ID_REQUIRED -> R.string.err_business_tax_id_required
        ErrorCode.NCF_NO_SEQUENCE -> R.string.err_ncf_no_sequence
        ErrorCode.NCF_EXPIRED -> R.string.err_ncf_expired
        ErrorCode.NCF_EXHAUSTED -> R.string.err_ncf_exhausted
        ErrorCode.SEQUENCE_OVERLAP -> R.string.err_sequence_overlap
        ErrorCode.SEQUENCE_RANGE -> R.string.err_sequence_range
        ErrorCode.SEQUENCE_EXPIRY_REQUIRED -> R.string.err_sequence_expiry_required
        ErrorCode.SEQUENCE_IN_USE -> R.string.err_sequence_in_use
        ErrorCode.NUMBER_USED -> R.string.err_number_used
        ErrorCode.NUMBER_INVALID -> R.string.err_number_invalid
        ErrorCode.NOT_EDITABLE -> R.string.err_not_editable
        ErrorCode.NOT_EDITABLE_FISCAL -> R.string.err_not_editable_fiscal
        ErrorCode.NOT_EDITABLE_CREDITED -> R.string.err_not_editable_credited
        ErrorCode.TOTAL_BELOW_PAID -> R.string.err_total_below_paid
        ErrorCode.CURRENCY_LOCKED -> R.string.err_currency_locked
        ErrorCode.PAYMENT_INVALID -> R.string.err_payment_invalid
        ErrorCode.PAYMENT_TOO_HIGH -> R.string.err_payment_too_high
        ErrorCode.PAYMENT_DATE -> R.string.err_payment_date
        ErrorCode.HAS_PAYMENTS -> R.string.err_has_payments
        ErrorCode.HAS_CREDIT_NOTES -> R.string.err_has_credit_notes
        ErrorCode.CREDIT_NOTE_FIRST -> R.string.err_credit_note_first
        ErrorCode.CREDIT_TOO_HIGH -> R.string.err_credit_too_high
        ErrorCode.QUOTE_NOT_ACCEPTED -> R.string.err_quote_not_accepted
        ErrorCode.CATEGORY_EMPTY, ErrorCode.NAME_EMPTY -> R.string.err_name_empty
        ErrorCode.CATEGORY_DUPLICATE -> R.string.err_category_duplicate
        ErrorCode.CATEGORY_IN_USE -> R.string.err_category_in_use
        ErrorCode.CATEGORY_PROTECTED -> R.string.err_category_protected
        ErrorCode.CLIENT_IN_USE -> R.string.err_client_in_use
        ErrorCode.NAME_DUPLICATE -> R.string.err_name_duplicate
        ErrorCode.IMAGE_TYPE -> R.string.err_image_type
        ErrorCode.IMAGE_TOO_BIG -> R.string.err_image_too_big
        ErrorCode.IMAGE_DAMAGED -> R.string.err_image_damaged
        ErrorCode.BACKUP_PASSWORD -> R.string.err_backup_password
        ErrorCode.BACKUP_INVALID -> R.string.err_backup_invalid
        ErrorCode.BACKUP_NEWER -> R.string.err_backup_newer
        ErrorCode.DRIVE_SETUP -> R.string.err_drive_setup
        ErrorCode.DRIVE_ACCESS -> R.string.err_drive_access
        ErrorCode.DRIVE_NETWORK -> R.string.err_drive_network
        ErrorCode.DRIVE_SERVICES -> R.string.err_drive_services
        ErrorCode.DRIVE_CANCELED -> R.string.err_drive_canceled
        ErrorCode.DRIVE_FULL -> R.string.err_drive_full
        ErrorCode.DRIVE_FAILED -> R.string.err_drive_failed
        ErrorCode.DRIVE_PASSWORD -> R.string.err_drive_password
        ErrorCode.UPDATE_NETWORK -> R.string.err_update_network
        ErrorCode.UPDATE_NONE -> R.string.err_update_none
        ErrorCode.UPDATE_UNSAFE -> R.string.err_update_unsafe
        ErrorCode.PRINTER_PERMISSION -> R.string.err_printer_permission
        ErrorCode.PRINTER_CONNECTION -> R.string.err_printer_connection
        ErrorCode.PRINTER_NETWORK -> R.string.err_printer_network
        ErrorCode.PRINTER_BLUETOOTH_OFF -> R.string.err_printer_bluetooth_off
        ErrorCode.NOT_FOUND -> R.string.err_not_found
        ErrorCode.UNKNOWN -> R.string.err_unknown
    }

package com.negovia.app.ui

import kotlinx.serialization.Serializable

@Serializable sealed interface Route {
    @Serializable data object Home : Route
    @Serializable data class Register(val id: Long = 0) : Route
    @Serializable data class Documents(val receivables: Boolean = false) : Route
    @Serializable data object Clients : Route

    @Serializable data object Onboarding : Route
    @Serializable data object Movements : Route
    @Serializable data object Reports : Route

    /** kind: nombre de DocKind para uno nuevo; id: borrador existente. */
    @Serializable data class Editor(val id: Long = 0, val kind: String = "INVOICE", val clientId: Long = 0) : Route
    @Serializable data class Document(val id: Long) : Route
    @Serializable data class Send(val id: Long) : Route
    @Serializable data class Sign(val id: Long) : Route
    @Serializable data class Payment(val documentId: Long) : Route
    @Serializable data class Receipt(val id: Long) : Route
    @Serializable data object Scanner : Route
    @Serializable data class ClientEdit(val id: Long = 0) : Route
    @Serializable data class ClientDetail(val id: Long) : Route

    @Serializable data object Settings : Route
    @Serializable data object Company : Route
    @Serializable data object Billing : Route
    @Serializable data object Accounts : Route
    @Serializable data object MessagesSettings : Route
    @Serializable data object Products : Route
    @Serializable data class Categories(val income: Boolean = false) : Route
    @Serializable data object Methods : Route
    @Serializable data object Printer : Route
    @Serializable data object Backup : Route
    @Serializable data object Updates : Route
}

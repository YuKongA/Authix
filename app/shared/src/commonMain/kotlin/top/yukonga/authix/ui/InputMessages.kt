package top.yukonga.authix.ui

import org.jetbrains.compose.resources.StringResource
import top.yukonga.authix.otp.InputFailure
import top.yukonga.authix.otp.InputFailure.Reason
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.validation_account_required
import top.yukonga.authix.resources.validation_clock_before_epoch
import top.yukonga.authix.resources.validation_duplicate_link_parameter
import top.yukonga.authix.resources.validation_export_name_contains_colon
import top.yukonga.authix.resources.validation_invalid_base32
import top.yukonga.authix.resources.validation_invalid_digits
import top.yukonga.authix.resources.validation_invalid_group
import top.yukonga.authix.resources.validation_invalid_key_length
import top.yukonga.authix.resources.validation_invalid_label_separator
import top.yukonga.authix.resources.validation_invalid_link
import top.yukonga.authix.resources.validation_invalid_link_encoding
import top.yukonga.authix.resources.validation_invalid_link_parameter
import top.yukonga.authix.resources.validation_invalid_link_path
import top.yukonga.authix.resources.validation_invalid_period
import top.yukonga.authix.resources.validation_key_required
import top.yukonga.authix.resources.validation_key_too_long
import top.yukonga.authix.resources.validation_link_missing_key
import top.yukonga.authix.resources.validation_link_too_long
import top.yukonga.authix.resources.validation_name_control_character
import top.yukonga.authix.resources.validation_name_too_long
import top.yukonga.authix.resources.validation_service_contains_colon
import top.yukonga.authix.resources.validation_service_mismatch
import top.yukonga.authix.resources.validation_unsupported_algorithm
import top.yukonga.authix.resources.validation_unsupported_counter
import top.yukonga.authix.resources.validation_unsupported_link

internal val InputFailure.messageResource: StringResource
    get() = when (reason) {
        Reason.ACCOUNT_REQUIRED -> Res.string.validation_account_required
        Reason.NAME_TOO_LONG -> Res.string.validation_name_too_long
        Reason.NAME_CONTROL_CHARACTER -> Res.string.validation_name_control_character
        Reason.INVALID_GROUP -> Res.string.validation_invalid_group
        Reason.KEY_REQUIRED -> Res.string.validation_key_required
        Reason.KEY_TOO_LONG -> Res.string.validation_key_too_long
        Reason.INVALID_KEY_LENGTH -> Res.string.validation_invalid_key_length
        Reason.INVALID_BASE32 -> Res.string.validation_invalid_base32
        Reason.UNSUPPORTED_ALGORITHM -> Res.string.validation_unsupported_algorithm
        Reason.INVALID_DIGITS -> Res.string.validation_invalid_digits
        Reason.INVALID_PERIOD -> Res.string.validation_invalid_period
        Reason.CLOCK_BEFORE_EPOCH -> Res.string.validation_clock_before_epoch
        Reason.LINK_TOO_LONG -> Res.string.validation_link_too_long
        Reason.UNSUPPORTED_LINK -> Res.string.validation_unsupported_link
        Reason.INVALID_LINK -> Res.string.validation_invalid_link
        Reason.LINK_MISSING_KEY -> Res.string.validation_link_missing_key
        Reason.INVALID_LINK_PATH -> Res.string.validation_invalid_link_path
        Reason.INVALID_LINK_ENCODING -> Res.string.validation_invalid_link_encoding
        Reason.INVALID_LABEL_SEPARATOR -> Res.string.validation_invalid_label_separator
        Reason.SERVICE_CONTAINS_COLON -> Res.string.validation_service_contains_colon
        Reason.SERVICE_MISMATCH -> Res.string.validation_service_mismatch
        Reason.INVALID_LINK_PARAMETER -> Res.string.validation_invalid_link_parameter
        Reason.DUPLICATE_LINK_PARAMETER -> Res.string.validation_duplicate_link_parameter
        Reason.UNSUPPORTED_COUNTER -> Res.string.validation_unsupported_counter
        Reason.EXPORT_NAME_CONTAINS_COLON -> Res.string.validation_export_name_contains_colon
    }

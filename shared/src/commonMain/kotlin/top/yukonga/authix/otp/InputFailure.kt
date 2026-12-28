package top.yukonga.authix.otp

class InputFailure(val reason: Reason) : IllegalArgumentException(reason.name) {
    enum class Reason {
        ACCOUNT_REQUIRED,
        NAME_TOO_LONG,
        NAME_CONTROL_CHARACTER,
        INVALID_GROUP,
        KEY_REQUIRED,
        KEY_TOO_LONG,
        INVALID_KEY_LENGTH,
        INVALID_BASE32,
        UNSUPPORTED_ALGORITHM,
        INVALID_DIGITS,
        INVALID_PERIOD,
        CLOCK_BEFORE_EPOCH,
        LINK_TOO_LONG,
        UNSUPPORTED_LINK,
        INVALID_LINK,
        LINK_MISSING_KEY,
        INVALID_LINK_PATH,
        INVALID_LINK_ENCODING,
        INVALID_LABEL_SEPARATOR,
        SERVICE_CONTAINS_COLON,
        SERVICE_MISMATCH,
        INVALID_LINK_PARAMETER,
        DUPLICATE_LINK_PARAMETER,
        UNSUPPORTED_COUNTER,
        EXPORT_NAME_CONTAINS_COLON,
    }
}

internal fun requireInput(condition: Boolean, reason: InputFailure.Reason) {
    if (!condition) throw InputFailure(reason)
}

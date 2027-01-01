package top.yukonga.authix.ui.transfer

import org.jetbrains.compose.resources.StringResource
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.account_file_bad_columns
import top.yukonga.authix.resources.account_file_bad_key
import top.yukonga.authix.resources.account_file_bad_link
import top.yukonga.authix.resources.account_file_bad_period
import top.yukonga.authix.resources.account_file_conflict
import top.yukonga.authix.resources.account_file_count
import top.yukonga.authix.resources.account_file_csv
import top.yukonga.authix.resources.account_file_empty
import top.yukonga.authix.resources.account_file_encrypted
import top.yukonga.authix.resources.account_file_invalid
import top.yukonga.authix.resources.account_file_json
import top.yukonga.authix.resources.account_file_label
import top.yukonga.authix.resources.account_file_missing_key
import top.yukonga.authix.resources.account_file_missing_name
import top.yukonga.authix.resources.account_file_txt
import top.yukonga.authix.resources.account_file_verify
import top.yukonga.authix.resources.account_file_write
import top.yukonga.authix.resources.auth_expired
import top.yukonga.authix.resources.transfer_accounts_changed
import top.yukonga.authix.resources.transfer_backup_count_limit
import top.yukonga.authix.resources.transfer_backup_decrypt
import top.yukonga.authix.resources.transfer_backup_encrypt
import top.yukonga.authix.resources.transfer_backup_invalid
import top.yukonga.authix.resources.transfer_backup_invalid_ids
import top.yukonga.authix.resources.transfer_backup_size_limit
import top.yukonga.authix.resources.transfer_backup_verify
import top.yukonga.authix.resources.transfer_backup_write
import top.yukonga.authix.resources.transfer_file_not_empty
import top.yukonga.authix.resources.transfer_file_read
import top.yukonga.authix.resources.transfer_file_read_denied
import top.yukonga.authix.resources.transfer_file_size_limit
import top.yukonga.authix.resources.transfer_file_write_denied
import top.yukonga.authix.resources.transfer_icon_pack_invalid
import top.yukonga.authix.resources.transfer_image_invalid
import top.yukonga.authix.resources.transfer_image_read
import top.yukonga.authix.resources.transfer_local_file_required
import top.yukonga.authix.resources.transfer_local_folder_required
import top.yukonga.authix.resources.transfer_migration_account_limit
import top.yukonga.authix.resources.transfer_migration_batch_mismatch
import top.yukonga.authix.resources.transfer_migration_invalid
import top.yukonga.authix.resources.transfer_migration_page_conflict
import top.yukonga.authix.resources.transfer_migration_page_limit
import top.yukonga.authix.resources.transfer_migration_size_limit
import top.yukonga.authix.resources.transfer_migration_version
import top.yukonga.authix.resources.transfer_no_accounts_selected
import top.yukonga.authix.resources.transfer_preview_required
import top.yukonga.authix.resources.transfer_qr_capacity
import top.yukonga.authix.resources.transfer_qr_export
import top.yukonga.authix.resources.transfer_qr_not_found
import top.yukonga.authix.resources.transfer_rejected_algorithm
import top.yukonga.authix.resources.transfer_rejected_digits
import top.yukonga.authix.resources.transfer_rejected_hotp
import top.yukonga.authix.resources.transfer_rejected_invalid_account
import top.yukonga.authix.resources.transfer_rejected_not_totp
import top.yukonga.authix.resources.transfer_select_backup
import top.yukonga.authix.resources.transfer_select_destination
import top.yukonga.authix.resources.transfer_source_backup
import top.yukonga.authix.resources.transfer_source_google
import top.yukonga.authix.resources.transfer_source_qr
import top.yukonga.authix.resources.transfer_verify_again
import top.yukonga.authix.transfer.ImportPreview
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import top.yukonga.authix.transfer.google.MigrationRejection
import top.yukonga.authix.transfer.plain.FileIssue

internal val TransferFailure.Reason.messageResource: StringResource
    get() = when (this) {
        Reason.ACCOUNTS_CHANGED -> Res.string.transfer_accounts_changed
        Reason.NO_ACCOUNTS_SELECTED -> Res.string.transfer_no_accounts_selected
        Reason.PREVIEW_REQUIRED -> Res.string.transfer_preview_required
        Reason.SELECT_BACKUP -> Res.string.transfer_select_backup
        Reason.VERIFY_AGAIN -> Res.string.transfer_verify_again
        Reason.SELECT_DESTINATION -> Res.string.transfer_select_destination
        Reason.AUTH_EXPIRED -> Res.string.auth_expired
        Reason.BACKUP_INVALID -> Res.string.transfer_backup_invalid
        Reason.BACKUP_ENCRYPT -> Res.string.transfer_backup_encrypt
        Reason.BACKUP_DECRYPT -> Res.string.transfer_backup_decrypt
        Reason.BACKUP_COUNT_LIMIT -> Res.string.transfer_backup_count_limit
        Reason.BACKUP_INVALID_IDS -> Res.string.transfer_backup_invalid_ids
        Reason.BACKUP_SIZE_LIMIT -> Res.string.transfer_backup_size_limit
        Reason.BACKUP_VERIFY -> Res.string.transfer_backup_verify
        Reason.BACKUP_WRITE -> Res.string.transfer_backup_write
        Reason.LOCAL_FOLDER_REQUIRED -> Res.string.transfer_local_folder_required
        Reason.LOCAL_FILE_REQUIRED -> Res.string.transfer_local_file_required
        Reason.FILE_NOT_EMPTY -> Res.string.transfer_file_not_empty
        Reason.FILE_WRITE_DENIED -> Res.string.transfer_file_write_denied
        Reason.FILE_READ_DENIED -> Res.string.transfer_file_read_denied
        Reason.FILE_SIZE_LIMIT -> Res.string.transfer_file_size_limit
        Reason.FILE_READ -> Res.string.transfer_file_read
        Reason.ACCOUNT_FILE_INVALID -> Res.string.account_file_invalid
        Reason.ACCOUNT_FILE_EMPTY -> Res.string.account_file_empty
        Reason.ACCOUNT_FILE_COUNT -> Res.string.account_file_count
        Reason.ACCOUNT_FILE_ENCRYPTED -> Res.string.account_file_encrypted
        Reason.ACCOUNT_FILE_LABEL -> Res.string.account_file_label
        Reason.ACCOUNT_FILE_WRITE -> Res.string.account_file_write
        Reason.ACCOUNT_FILE_VERIFY -> Res.string.account_file_verify
        Reason.QR_EXPORT -> Res.string.transfer_qr_export
        Reason.QR_CAPACITY -> Res.string.transfer_qr_capacity
        Reason.IMAGE_INVALID -> Res.string.transfer_image_invalid
        Reason.IMAGE_READ -> Res.string.transfer_image_read
        Reason.QR_NOT_FOUND -> Res.string.transfer_qr_not_found
        Reason.MIGRATION_INVALID -> Res.string.transfer_migration_invalid
        Reason.MIGRATION_SIZE_LIMIT -> Res.string.transfer_migration_size_limit
        Reason.MIGRATION_ACCOUNT_LIMIT -> Res.string.transfer_migration_account_limit
        Reason.MIGRATION_VERSION -> Res.string.transfer_migration_version
        Reason.MIGRATION_PAGE_LIMIT -> Res.string.transfer_migration_page_limit
        Reason.MIGRATION_BATCH_MISMATCH -> Res.string.transfer_migration_batch_mismatch
        Reason.MIGRATION_PAGE_CONFLICT -> Res.string.transfer_migration_page_conflict
        Reason.ICON_PACK_INVALID -> Res.string.transfer_icon_pack_invalid
    }

internal val MigrationRejection.Reason.messageResource: StringResource
    get() = when (this) {
        MigrationRejection.Reason.HOTP -> Res.string.transfer_rejected_hotp
        MigrationRejection.Reason.NOT_TOTP -> Res.string.transfer_rejected_not_totp
        MigrationRejection.Reason.ALGORITHM -> Res.string.transfer_rejected_algorithm
        MigrationRejection.Reason.DIGITS -> Res.string.transfer_rejected_digits
        MigrationRejection.Reason.INVALID_ACCOUNT -> Res.string.transfer_rejected_invalid_account
    }

internal val FileIssue.Reason.messageResource: StringResource
    get() = when (this) {
        FileIssue.Reason.INVALID -> Res.string.transfer_rejected_invalid_account
        FileIssue.Reason.MISSING_NAME -> Res.string.account_file_missing_name
        FileIssue.Reason.MISSING_KEY -> Res.string.account_file_missing_key
        FileIssue.Reason.KEY -> Res.string.account_file_bad_key
        FileIssue.Reason.TYPE -> Res.string.transfer_rejected_not_totp
        FileIssue.Reason.ALGORITHM -> Res.string.transfer_rejected_algorithm
        FileIssue.Reason.DIGITS -> Res.string.transfer_rejected_digits
        FileIssue.Reason.PERIOD -> Res.string.account_file_bad_period
        FileIssue.Reason.CONFLICT -> Res.string.account_file_conflict
        FileIssue.Reason.URI -> Res.string.account_file_bad_link
        FileIssue.Reason.COLUMNS -> Res.string.account_file_bad_columns
    }

internal val ImportPreview.Source.labelResource: StringResource
    get() = when (this) {
        ImportPreview.Source.BACKUP -> Res.string.transfer_source_backup
        ImportPreview.Source.GOOGLE -> Res.string.transfer_source_google
        ImportPreview.Source.QR -> Res.string.transfer_source_qr
        ImportPreview.Source.JSON -> Res.string.account_file_json
        ImportPreview.Source.CSV -> Res.string.account_file_csv
        ImportPreview.Source.TXT -> Res.string.account_file_txt
    }

package com.dreamlife.app.remote

/**
 * Feature flag for the Google Drive export/import UI.
 *
 * The implementation (DriveClient, GoogleAuthManager, ExportImportController) is complete
 * and tested locally, but the live Google round-trip still needs the repo owner's
 * Google Cloud OAuth setup. Until that is done and verified on a device, the overflow
 * menu shows "Not implemented" instead of running the flow.
 *
 * Flip to true as part of #20 (Finalize Google Drive export/import); the controller is
 * then wired into the UI automatically.
 */
object DriveExportConfig {
    const val ENABLED = false
}

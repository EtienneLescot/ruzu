package com.agydots.dot.vault

import kotlinx.serialization.Serializable
import java.net.URI

@Serializable
data class GpmExtensionConfig(
    val enabled: Boolean = false,
    val googleConnected: Boolean = false,
    val passwordsSyncEnabled: Boolean = false,
    val accountHint: String? = null,
    val autoApproveLogins: Boolean = false,
    val allowAccountCreation: Boolean = true,
    val updatedAt: Long = 0L
)

@Serializable
data class ActivateGpmResponse(
    val ok: Boolean = true,
    val mode: String = "",
    val gpm: GpmExtensionConfig = GpmExtensionConfig()
)

@Serializable
data class GpmExtensionResponse(
    val gpm: GpmExtensionConfig = GpmExtensionConfig()
)

@Serializable
data class ConnectedSiteRecord(
    val domain: String,
    val lastUrl: String = "",
    val connectedAt: Long = 0L
)

@Serializable
data class ActiveTabInfo(
    val domain: String,
    val url: String
)

@Serializable
data class ConnectionsResponse(
    val sites: List<ConnectedSiteRecord> = emptyList(),
    val activeTab: ActiveTabInfo? = null
)

@Serializable
data class StartConnectionRequest(
    val domain: String? = null,
    val url: String? = null
)

@Serializable
data class DisconnectSiteResponse(
    val ok: Boolean = true,
    val removedCookies: Int = 0,
    val sites: List<ConnectedSiteRecord> = emptyList()
)

@Serializable
data class GpmExtensionPatchRequest(
    val enabled: Boolean? = null,
    val googleConnected: Boolean? = null,
    val accountHint: String? = null,
    val autoApproveLogins: Boolean? = null,
    val allowAccountCreation: Boolean? = null
)

@Serializable
data class StartAgentConnectionResponse(
    val ok: Boolean = true,
    val mode: String = "agent",
    val domain: String = "",
    val targetUrl: String = ""
)

@Serializable
data class VaultChoiceOption(
    val id: String,
    val label: String,
    val description: String? = null,
    val secondary: Boolean = false
)

@Serializable
data class VaultChooseRequest(
    val choiceId: String
)

@Serializable
data class VaultPreviewField(
    val label: String,
    val value: String
)

@Serializable
data class VaultApprovalRequest(
    val id: String,
    val kind: String = "login",
    val domain: String,
    val tabUrl: String = "",
    val title: String? = null,
    val reason: String = "",
    val promptHint: String? = null,
    val matchCode: String? = null,
    val digits: Int? = null,
    val choices: List<VaultChoiceOption>? = null,
    val previewFields: List<VaultPreviewField>? = null,
    val secondaryLabel: String? = null,
    val allowCancel: Boolean = true,
    val suggestedEmail: String? = null,
    val gpmEnabled: Boolean = false,
    val hubPublicKeySpkiB64: String,
    val hubPublicKeyRawB64: String = "",
    val createdAt: Long = 0L,
    val expiresAt: Long = 0L
)

@Serializable
data class ConnectorView(
    val id: String,
    val kind: String,
    val displayName: String,
    val description: String = "",
    val connected: Boolean = false,
    val enabled: Boolean = false,
    val autonomy: String = "ask_before_write",
    val accountLabel: String? = null,
    val authMode: String? = null,
    val remoteUrl: String? = null,
    val capabilities: List<String> = emptyList(),
    val toolsCount: Int = 0,
    val updatedAt: Long = 0L
)

@Serializable
data class RemoteMcpPreset(
    val id: String,
    val name: String,
    val description: String = "",
    val defaultUrl: String = "",
    val authHint: String = "",
    val docsUrl: String? = null,
    val supportsOAuth: Boolean = false
)

@Serializable
data class RemoteMcpConfigRequest(
    val name: String,
    val url: String,
    val authToken: String? = null,
    val headerName: String? = null,
    val autonomy: String = "ask_before_write",
    val skipVerify: Boolean = false
)

@Serializable
data class EmailPreset(
    val id: String,
    val label: String,
    val imapHost: String,
    val imapPort: Int = 993,
    val imapSecure: Boolean = true,
    val smtpHost: String,
    val smtpPort: Int = 465,
    val smtpSecure: Boolean = true
)

@Serializable
data class ConnectorsListResponse(
    val connectors: List<ConnectorView> = emptyList(),
    val emailPresets: List<EmailPreset> = emptyList(),
    val remoteMcpPresets: List<RemoteMcpPreset> = emptyList()
)

@Serializable
data class ConnectorPatchRequest(
    val enabled: Boolean? = null,
    val autonomy: String? = null
)

@Serializable
data class ConnectorMutationResponse(
    val ok: Boolean = true,
    val connector: ConnectorView? = null,
    val connectors: List<ConnectorView> = emptyList(),
    val error: String? = null
)

@Serializable
data class GoogleOAuthStartRequest(
    val clientId: String? = null,
    val clientSecret: String? = null
)

@Serializable
data class GoogleOAuthStartResponse(
    val ok: Boolean = true,
    val authUrl: String = "",
    val state: String = "",
    val mode: String = "relay",
    val redirectUri: String = ""
)

@Serializable
data class GoogleOAuthExchangeRequest(
    val state: String,
    val code: String
)

@Serializable
data class McpOAuthStartRequest(
    val preset: String? = null,
    val name: String? = null,
    val url: String? = null,
    val autonomy: String = "ask_before_write"
)

@Serializable
data class McpOAuthStartResponse(
    val ok: Boolean = true,
    val authorizeUrl: String = "",
    val state: String = "",
    val mode: String = "direct_vm",
    val displayName: String = "",
    val mcpUrl: String = "",
    val error: String? = null
)

@Serializable
data class EnginePluginEntry(
    val engineId: String = "",
    val name: String = "",
    val enabled: Boolean = true,
    val version: String? = null,
    val description: String? = null
)

@Serializable
data class EngineMcpEntry(
    val engineId: String = "",
    val name: String = "",
    val transport: String = "http",
    val url: String? = null,
    val command: String? = null,
    val bridgeable: Boolean = true,
    val alreadyShared: Boolean = false,
    val sharedConnectorId: String? = null
)

@Serializable
data class EngineGatewayInventory(
    val engineId: String = "",
    val engineName: String = "",
    val installed: Boolean = false,
    val active: Boolean = false,
    val hasCredentials: Boolean = false,
    val supportsPluginCli: Boolean = false,
    val plugins: List<EnginePluginEntry> = emptyList(),
    val mcpServers: List<EngineMcpEntry> = emptyList()
)

@Serializable
data class BridgedStdioRecord(
    val id: String = "",
    val name: String = "",
    val sourceEngine: String = "",
    val command: String = "",
    val enabled: Boolean = true
)

@Serializable
data class GatewayOverviewResponse(
    val ok: Boolean = true,
    val activeEngineId: String = "agy",
    val engines: List<EngineGatewayInventory> = emptyList(),
    val bridgedStdio: List<BridgedStdioRecord> = emptyList(),
    val multiAcpActiveWorkers: List<String> = emptyList()
)

@Serializable
data class BridgeMcpRequest(
    val engineId: String,
    val mcpName: String
)

@Serializable
data class GatewayActionResponse(
    val ok: Boolean = true,
    val overview: GatewayOverviewResponse? = null,
    val error: String? = null
)

@Serializable
data class EmailImapConfigRequest(
    val preset: String? = null,
    val email: String,
    val password: String,
    val imapHost: String? = null,
    val imapPort: Int? = null,
    val imapSecure: Boolean? = null,
    val smtpHost: String? = null,
    val smtpPort: Int? = null,
    val smtpSecure: Boolean? = null,
    val displayName: String? = null,
    val autonomy: String? = null
)

@Serializable
data class StartGoogleAuthResponse(
    val approval: VaultApprovalRequest,
    val tabUrl: String = ""
)

@Serializable
data class SingleApprovalResponse(
    val approval: VaultApprovalRequest
)

@Serializable
data class VaultApprovalsResponse(
    val approvals: List<VaultApprovalRequest> = emptyList()
)

@Serializable
data class VaultApproveGpmRequest(
    val email: String? = null
)

@Serializable
data class VaultApproveGpmOutcome(
    val ok: Boolean = false,
    val needsMobileAuth: Boolean = false,
    val error: String? = null
)

@Serializable
data class VaultFulfillRequest(
    val clientPublicKeySpkiB64: String,
    val ivB64: String,
    val ciphertextB64: String,
    val approvedDomain: String
)

@Serializable
data class VaultRejectRequest(
    val reason: String? = null
)

@Serializable
data class SessionCookieEntry(
    val name: String,
    val value: String,
    val domain: String? = null,
    val path: String? = null,
    val secure: Boolean? = null,
    val httpOnly: Boolean? = null,
    val sameSite: String? = null,
    val url: String? = null
)

data class CapturedMobileSession(
    val sessionUrl: String,
    val cookies: List<SessionCookieEntry>,
    val localStorage: Map<String, String> = emptyMap(),
    val sessionStorage: Map<String, String> = emptyMap()
)

@Serializable
data class VaultFulfillResponse(
    val ok: Boolean = false,
    val nextStep: String = "done",
    val promptHint: String? = null,
    val nextApproval: VaultApprovalRequest? = null,
    val error: String? = null
)

@Serializable
data class VaultApprovalStatusResponse(
    val ok: Boolean = false,
    val nextStep: String = "2fa_push",
    val promptHint: String? = null,
    val error: String? = null
)

@Serializable
data class VaultSecretPayload(
    val username: String = "",
    val password: String = "",
    val totpSecret: String? = null,
    val mode: String? = null,
    val otpCode: String? = null,
    val sessionUrl: String? = null,
    val cookies: List<SessionCookieEntry>? = null,
    val localStorage: Map<String, String>? = null,
    val sessionStorage: Map<String, String>? = null
)

fun normalizeVaultDomain(raw: String): String {
    val trimmed = raw.trim().lowercase()
    if (trimmed.isEmpty()) return ""
    return runCatching {
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val host = URI(withScheme).host?.lowercase().orEmpty()
        if (host.isNotEmpty()) host.removePrefix("www.") else ""
    }.getOrDefault("").ifEmpty {
        trimmed
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore(':')
            .removePrefix("www.")
    }
}

fun maskVaultUsername(username: String): String {
    val clean = username.trim()
    if (clean.isEmpty()) return ""
    val atIdx = clean.indexOf('@')
    if (atIdx > 0) {
        val local = clean.substring(0, atIdx)
        val domain = clean.substring(atIdx)
        val prefix = local.take(if (local.length <= 2) 1 else 2)
        return "$prefix***$domain"
    }
    return if (clean.length <= 2) "${clean.first()}***" else "${clean.take(2)}***"
}

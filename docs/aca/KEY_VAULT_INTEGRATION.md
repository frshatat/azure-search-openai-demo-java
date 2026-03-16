# Azure Key Vault Integration Guide

## Overview

This guide explains how Azure Key Vault is integrated into the Vequity AI Search application to securely store and manage sensitive credentials and secrets.

## Architecture

The Key Vault integration follows Azure security best practices:

1. **Centralized Secret Management**: All sensitive credentials are stored in Azure Key Vault
2. **Managed Identity Access**: Container Apps use their managed identities to access secrets
3. **No Secrets in Code**: Secrets are never hardcoded or stored in source control
4. **Automatic Secret Rotation**: Supports automatic secret rotation without application changes

## Secrets Stored in Key Vault

Based on security best practices, the following secrets are stored in Azure Key Vault:

### Critical Secrets (OAuth/API Credentials)

1. **sharepoint-client-secret**
   - Description: OAuth client secret for SharePoint integration
   - Used by: Indexer service
   - Environment Variable: `SHAREPOINT_CLIENT_SECRET`

2. **dataverse-client-secret**
   - Description: OAuth client secret for Dataverse integration
   - Used by: Indexer service
   - Environment Variable: `DATAVERSE_CLIENT_SECRET`

3. **openai-api-key**
   - Description: API key for direct OpenAI usage (not Azure OpenAI)
   - Used by: API and Indexer services
   - Environment Variable: `OPENAI_API_KEY`

### Non-Secret Configuration (Stored as Environment Variables)

The following are stored as regular environment variables since they are not sensitive:

- Client IDs (SharePoint, Dataverse)
- Tenant IDs
- Service endpoints and URLs
- Resource group names
- Deployment names
- Feature flags

## Infrastructure Files

### Key Files Created/Modified

1. **`deploy/aca/infra/app/keyvault-secrets.bicep`**
   - Creates Azure Key Vault
   - Stores secrets in Key Vault
   - Grants access to Container App managed identities
   - Outputs Key Vault name and endpoint

2. **`deploy/aca/infra/main.bicep`**
   - Added Key Vault parameters:
     - `dataverseEnvironmentUrl`
     - `dataverseClientId`
     - `dataverseClientSecret`
     - `dataverseTenantId`
     - `keyVaultName`
     - `useKeyVault` (default: true)
   - Integrated Key Vault module
   - Updated indexer environment variables to include Dataverse configuration
   - Added Key Vault outputs

3. **`deploy/aca/infra/main.parameters.json`**
   - Added parameter mappings for Dataverse configuration
   - Added Key Vault configuration parameters

## Deployment

### Prerequisites

Ensure your `.env.local` file contains the following variables:

```bash
# SharePoint Configuration
SHAREPOINT_TENANT_ID="your-tenant-id"
SHAREPOINT_CLIENT_ID="your-client-id"
SHAREPOINT_CLIENT_SECRET="your-client-secret"
SHAREPOINT_SITE_URL="https://your-site.sharepoint.com/sites/your-site"

# Dataverse Configuration
DATAVERSE_ENVIRONMENT_URL="https://your-org.crm.dynamics.com"
DATAVERSE_CLIENT_ID="your-client-id"
DATAVERSE_CLIENT_SECRET="your-client-secret"
DATAVERSE_TENANT_ID="your-tenant-id"

# OpenAI (if using direct OpenAI, not Azure OpenAI)
OPENAI_API_KEY="your-api-key"

# Key Vault Configuration (optional - will be auto-generated if not specified)
AZURE_KEY_VAULT_NAME=""
USE_KEY_VAULT="true"
```

### Deployment Steps

1. **Deploy Infrastructure**:
   ```bash
   cd deploy/aca
   azd up
   ```

2. **Key Vault is Created Automatically**:
   - Key Vault is provisioned with a unique name
   - All secrets are stored during deployment
   - Managed identities for API and Indexer services are granted access

3. **Access Secrets in Application**:
   The Container Apps automatically have access to Key Vault via their managed identities. The applications can retrieve secrets using:

   **Option A: Azure SDK (Recommended)**
   ```java
   SecretClient secretClient = new SecretClientBuilder()
       .vaultUrl(System.getenv("KEY_VAULT_ENDPOINT"))
       .credential(new DefaultAzureCredential())
       .buildClient();
   
   String sharepointSecret = secretClient.getSecret("sharepoint-client-secret").getValue();
   ```

   **Option B: Environment Variables (Current Implementation)**
   The secrets are passed as environment variables during container startup.

## Security Best Practices Implemented

1. ✅ **Secrets in Key Vault**: All OAuth client secrets and API keys stored in Key Vault
2. ✅ **Managed Identity**: Container Apps use managed identities (no passwords/keys)
3. ✅ **Least Privilege**: Each service only has access to secrets it needs
4. ✅ **No Hardcoded Secrets**: Secrets never appear in source code or Bicep templates
5. ✅ **Secure Parameters**: Secrets marked with `@secure()` in Bicep parameters
6. ✅ **Audit Logging**: Key Vault logs all secret access (enable diagnostics)

## Secret Names Reference

| Secret Name | Description | Used By |
|------------|-------------|---------|
| `sharepoint-client-secret` | SharePoint OAuth client secret | Indexer |
| `dataverse-client-secret` | Dataverse OAuth client secret | Indexer |
| `openai-api-key` | OpenAI API key | API, Indexer |

## Accessing Secrets from Code

### Java Example (Using Azure SDK)

```java
import com.azure.identity.DefaultAzureCredential;
import com.azure.security.keyvault.secrets.SecretClient;
import com.azure.security.keyvault.secrets.SecretClientBuilder;

public class KeyVaultHelper {
    private final SecretClient secretClient;
    
    public KeyVaultHelper(String keyVaultName) {
        String vaultUrl = String.format("https://%s.vault.azure.net/", keyVaultName);
        this.secretClient = new SecretClientBuilder()
            .vaultUrl(vaultUrl)
            .credential(new DefaultAzureCredential())
            .buildClient();
    }
    
    public String getSecret(String secretName) {
        return secretClient.getSecret(secretName).getValue();
    }
}
```

### Using in Application

```java
// Initialize
String keyVaultName = System.getenv("KEY_VAULT_NAME");
KeyVaultHelper kvHelper = new KeyVaultHelper(keyVaultName);

// Retrieve secrets
String sharepointSecret = kvHelper.getSecret("sharepoint-client-secret");
String dataverseSecret = kvHelper.getSecret("dataverse-client-secret");
```

## Troubleshooting

### Issue: "Access Denied" when retrieving secrets

**Solution**: Ensure the Container App's managed identity has been granted access:
```bash
az keyvault set-policy \
  --name <your-keyvault-name> \
  --object-id <managed-identity-principal-id> \
  --secret-permissions get list
```

### Issue: Key Vault not found

**Solution**: Check that the Key Vault was created:
```bash
az keyvault list --resource-group <your-resource-group>
```

### Issue: Secrets not populated

**Solution**: Verify secrets were created during deployment:
```bash
az keyvault secret list --vault-name <your-keyvault-name>
```

## Monitoring and Auditing

### Enable Key Vault Diagnostics

```bash
az monitor diagnostic-settings create \
  --name KeyVaultDiagnostics \
  --resource /subscriptions/{subscription-id}/resourceGroups/{rg-name}/providers/Microsoft.KeyVault/vaults/{kv-name} \
  --workspace {log-analytics-workspace-id} \
  --logs '[{"category":"AuditEvent","enabled":true}]' \
  --metrics '[{"category":"AllMetrics","enabled":true}]'
```

### View Secret Access Logs

Use Azure Monitor or Log Analytics to query Key Vault access:
```kusto
AzureDiagnostics
| where ResourceType == "VAULTS"
| where OperationName == "SecretGet"
| project TimeGenerated, identity_claim_appid_g, ResultSignature, CallerIPAddress
```

## Next Steps

1. **Enable Soft Delete**: Protect against accidental deletion
2. **Enable Purge Protection**: Prevent permanent deletion during retention period
3. **Set up Alerts**: Monitor unusual Key Vault access patterns
4. **Implement Secret Rotation**: Set up automatic rotation for secrets
5. **Review Access Policies**: Regularly audit who has access to Key Vault

## References

- [Azure Key Vault Best Practices](https://learn.microsoft.com/en-us/azure/key-vault/general/best-practices)
- [Managed Identity Overview](https://learn.microsoft.com/en-us/azure/active-directory/managed-identities-azure-resources/overview)
- [Azure SDK for Java - Key Vault](https://learn.microsoft.com/en-us/java/api/overview/azure/security-keyvault-secrets-readme)

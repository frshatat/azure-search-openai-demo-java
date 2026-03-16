# Key Vault Secret Migration Summary

## Secrets to Store in Azure Key Vault

Based on Azure security best practices, the following secrets from your `.env.local` file should be stored in Azure Key Vault:

### ✅ Secrets Being Stored in Key Vault

| Environment Variable | Key Vault Secret Name | Reason | Risk Level |
|---------------------|----------------------|---------|------------|
| `SHAREPOINT_CLIENT_SECRET` | `sharepoint-client-secret` | OAuth client secret - grants access to SharePoint data | **CRITICAL** |
| `DATAVERSE_CLIENT_SECRET` | `dataverse-client-secret` | OAuth client secret - grants access to Dataverse data | **CRITICAL** |
| `OPENAI_API_KEY` | `openai-api-key` | API key for direct OpenAI access (if used) | **HIGH** |

### ℹ️ Configuration Values (NOT Stored in Key Vault)

These values are NOT sensitive and can remain as environment variables:

| Environment Variable | Type | Reason |
|---------------------|------|--------|
| `SHAREPOINT_TENANT_ID` | Identifier | Public tenant identifier |
| `SHAREPOINT_CLIENT_ID` | Identifier | Public application ID |
| `SHAREPOINT_SITE_URL` | URL | Public endpoint |
| `DATAVERSE_ENVIRONMENT_URL` | URL | Public endpoint |
| `DATAVERSE_CLIENT_ID` | Identifier | Public application ID |
| `DATAVERSE_TENANT_ID` | Identifier | Public tenant identifier |
| All `AZURE_*` resource names | Configuration | Public resource identifiers |

## What Happens During Deployment

### Before (Current State - .env.local)
```bash
SHAREPOINT_CLIENT_SECRET="<sharepoint-client-secret>"
DATAVERSE_CLIENT_SECRET="<dataverse-client-secret>"
```

### After (Deployed to Key Vault)
```bash
# Secrets are stored in Azure Key Vault
# Applications retrieve them using managed identity
# .env.local contains empty values or Key Vault references

SHAREPOINT_CLIENT_SECRET=""  # Retrieved from Key Vault at runtime
DATAVERSE_CLIENT_SECRET=""   # Retrieved from Key Vault at runtime
AZURE_KEY_VAULT_NAME="kv-xxxxx"  # Generated during deployment
```

## Migration Steps

### 1. Current .env.local Values (Keep These Temporarily)
Keep your current `.env.local` file as-is for the initial deployment. The secrets will be:
- Read from `.env.local` during deployment
- Stored in Key Vault automatically
- Accessible to Container Apps via managed identity

### 2. After Deployment
Once deployed, you can:
- Remove the plain text secrets from `.env.local` (optional)
- Store `.env.local` without secrets in source control (optional)
- Secrets remain securely in Key Vault

### 3. For Future Deployments
To update secrets:
```bash
# Option 1: Update via Azure CLI
az keyvault secret set \
  --vault-name <your-keyvault-name> \
  --name sharepoint-client-secret \
  --value "new-secret-value"

# Option 2: Update via Azure Portal
# Navigate to Key Vault → Secrets → Select secret → New Version
```

## Security Improvements

### Before Key Vault Integration
- ❌ Secrets in plain text in `.env.local`
- ❌ Risk of accidental commit to source control
- ❌ Difficult to rotate secrets
- ❌ No audit trail of secret access
- ❌ Secrets must be managed per environment

### After Key Vault Integration
- ✅ Secrets encrypted in Key Vault
- ✅ No secrets in source control
- ✅ Easy secret rotation without redeployment
- ✅ Complete audit trail via Azure Monitor
- ✅ Centralized secret management
- ✅ Automatic secret backup and recovery
- ✅ Support for secret versioning
- ✅ Managed identity authentication (no passwords)

## Secrets NOT Stored (By Design)

These connection strings/keys are managed by Azure automatically:

| Service | How Keys are Managed |
|---------|---------------------|
| Azure Storage | Managed Identity (no keys needed) |
| Azure Cosmos DB | Managed Identity (no keys needed) |
| Azure Search | Managed Identity (no keys needed) |
| Azure OpenAI | Managed Identity (no keys needed) |
| Azure Service Bus | Managed Identity (no keys needed) |
| Application Insights | Connection string via env var (low risk) |

## Validation Checklist

After deployment, verify:

- [ ] Key Vault is created in resource group
- [ ] Three secrets are stored: `sharepoint-client-secret`, `dataverse-client-secret`, `openai-api-key`
- [ ] Indexer managed identity has Key Vault access policy
- [ ] API managed identity has Key Vault access policy
- [ ] Application can retrieve secrets successfully
- [ ] No secrets appear in container logs

## Cost Considerations

| Item | Cost | Notes |
|------|------|-------|
| Key Vault (Standard) | ~$0.03 per 10,000 operations | Minimal cost |
| Secrets storage | $0.03 per secret per month | 3 secrets = ~$0.09/month |
| **Total Estimated** | **~$5-10/month** | Including operations |

## Support Contact

For issues or questions about Key Vault integration:
1. Check troubleshooting section in KEY_VAULT_INTEGRATION.md
2. Review Azure Key Vault audit logs
3. Verify managed identity permissions

## Files Modified

1. ✅ `deploy/aca/infra/app/keyvault-secrets.bicep` - Created
2. ✅ `deploy/aca/infra/main.bicep` - Modified (added Key Vault integration)
3. ✅ `deploy/aca/infra/main.parameters.json` - Modified (added parameters)
4. ✅ `docs/aca/KEY_VAULT_INTEGRATION.md` - Created (detailed guide)
5. ✅ `docs/aca/KEY_VAULT_MIGRATION.md` - Created (this file)

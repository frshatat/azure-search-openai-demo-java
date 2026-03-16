metadata description = 'Creates Azure Key Vault and stores application secrets'

param name string
param location string = resourceGroup().location
param tags object = {}

@description('Principal IDs that need access to Key Vault secrets')
param principalIds array = []

@description('SharePoint OAuth client secret')
@secure()
param sharepointClientSecret string = ''

@description('Dataverse OAuth client secret')
@secure()
param dataverseClientSecret string = ''

@description('OpenAI API key (if using direct OpenAI)')
@secure()
param openAiApiKey string = ''

// Create Key Vault
module keyVault '../../../shared/security/keyvault.bicep' = {
  name: 'keyvault-deployment'
  params: {
    name: name
    location: location
    tags: tags
  }
}

// Store SharePoint client secret
module sharepointSecretModule '../../../shared/security/keyvault-secret.bicep' = if (!empty(sharepointClientSecret)) {
  name: 'sharepoint-client-secret'
  params: {
    name: 'sharepoint-client-secret'
    keyVaultName: keyVault.outputs.name
    secretValue: sharepointClientSecret
    contentType: 'application/x-client-secret'
    tags: tags
  }
}

// Store Dataverse client secret
module dataverseSecretModule '../../../shared/security/keyvault-secret.bicep' = if (!empty(dataverseClientSecret)) {
  name: 'dataverse-client-secret'
  params: {
    name: 'dataverse-client-secret'
    keyVaultName: keyVault.outputs.name
    secretValue: dataverseClientSecret
    contentType: 'application/x-client-secret'
    tags: tags
  }
}

// Store OpenAI API key (for direct OpenAI usage, not Azure OpenAI)
module openAiSecretModule '../../../shared/security/keyvault-secret.bicep' = if (!empty(openAiApiKey)) {
  name: 'openai-api-key'
  params: {
    name: 'openai-api-key'
    keyVaultName: keyVault.outputs.name
    secretValue: openAiApiKey
    contentType: 'application/x-api-key'
    tags: tags
  }
}

// Grant access to specified principals (e.g., Container Apps managed identities)
module keyVaultAccess '../../../shared/security/keyvault-access.bicep' = [for principalId in principalIds: if (!empty(principalId)) {
  name: 'keyvault-access-${uniqueString(principalId)}'
  params: {
    keyVaultName: keyVault.outputs.name
    principalId: principalId
    permissions: {
      secrets: ['get', 'list']
    }
  }
}]

output keyVaultId string = keyVault.outputs.id
output keyVaultName string = keyVault.outputs.name
output keyVaultEndpoint string = keyVault.outputs.endpoint

output sharepointClientSecretName string = 'sharepoint-client-secret'
output dataverseClientSecretName string = 'dataverse-client-secret'
output openAiApiKeyName string = 'openai-api-key'

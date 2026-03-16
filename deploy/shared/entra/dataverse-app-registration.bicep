// Dataverse app registration for vequity-indexer-api
// App-only (server-to-server) setup: no Azure AD permissions required
// Access control is handled via Application User + security roles in Dataverse environment

extension 'br:mcr.microsoft.com/bicep/extensions/microsoftgraph/v1.0:0.1.9-preview'
param displayName string = 'vequity-indexer-api-dataverse'
param signInAudience string = 'AzureADMyOrg'

// Generate an 8-character pseudo-random suffix based on the resource group
var randomSuffix = substring(uniqueString(resourceGroup().id), 0, 8)

resource application 'Microsoft.Graph/applications@v1.0' = {
  displayName: '${displayName}-${randomSuffix}'
  uniqueName: '${displayName}-${randomSuffix}'
  signInAudience: signInAudience
  // No requiredResourceAccess for app-only Dataverse
  // Access granted via Application User in Dataverse environment
}

resource servicePrincipal 'Microsoft.Graph/servicePrincipals@v1.0' = {
  appId: application.appId
}

output appId string = application.appId
output displayName string = application.displayName
output objectId string = application.id

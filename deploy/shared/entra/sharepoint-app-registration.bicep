//SharePoint app registration for vequity-indexer-api
//Follows the same pattern as app-registration.bicep

extension 'br:mcr.microsoft.com/bicep/extensions/microsoftgraph/v1.0:0.1.9-preview'
param displayName string = 'vequity-indexer-api-sharepoint'
param signInAudience string = 'AzureADMyOrg'

// Generate an 8-character pseudo-random suffix based on the resource group
var randomSuffix = substring(uniqueString(resourceGroup().id), 0, 8)

resource application 'Microsoft.Graph/applications@v1.0' = {
  displayName: '${displayName}-${randomSuffix}'
  uniqueName: '${displayName}-${randomSuffix}'
  signInAudience: signInAudience
  requiredResourceAccess: [
    {
      // Microsoft Graph API
      resourceAppId: '00000003-0000-0000-c000-000000000000'
      resourceAccess: [
        {
          // Sites.ReadWrite.All (Application permission)
          id: '9492366f-7969-46a4-8d15-ed1a20078fff'
          type: 'Role'
        }
        {
          // Files.ReadWrite.All (Application permission)  
          id: '75359482-378d-4052-8f01-80520e7db3cd'
          type: 'Role'
        }
      ]
    }
  ]
}

resource servicePrincipal 'Microsoft.Graph/servicePrincipals@v1.0' = {
  appId: application.appId
}

output appId string = application.appId
output displayName string = application.displayName
output objectId string = application.id

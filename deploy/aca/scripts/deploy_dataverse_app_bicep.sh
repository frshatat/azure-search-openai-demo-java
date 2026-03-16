#!/bin/zsh

# Create Dataverse App Registration using Bicep (standalone)
# - Deploys Bicep module to create the app + service principal
# - Creates a client secret via Azure CLI
# - Saves values to azd environment: DATAVERSE_CLIENT_ID, DATAVERSE_CLIENT_SECRET

set -euo pipefail

# Get script directory and navigate to azd project root
SCRIPT_DIR="${0:A:h}"
AZD_PROJECT_DIR="${SCRIPT_DIR}/.."

print "🚀 Creating Dataverse App Registration..."

# Verify dependencies
if ! command -v az &>/dev/null; then
  print "❌ Azure CLI is required but not installed." >&2
  exit 1
fi
if ! command -v azd &>/dev/null; then
  print "❌ Azure Developer CLI is required but not installed." >&2
  exit 1
fi
if ! command -v jq &>/dev/null; then
  print "❌ jq is required but not installed." >&2
  exit 1
fi

# Change to azd project directory
cd "$AZD_PROJECT_DIR"

# Resolve current resource group from azd outputs
RESOURCE_GROUP=$(azd env get-value AZURE_RESOURCE_GROUP 2>/dev/null || true)
if [[ -z "$RESOURCE_GROUP" ]]; then
  print "❌ AZURE_RESOURCE_GROUP not found. Run 'azd provision' first or set the env." >&2
  exit 1
fi

print "📋 Using Resource Group: $RESOURCE_GROUP"

# Deploy the Bicep to create app registration
print "🧱 Deploying Bicep for Dataverse app registration..."
az deployment group create \
  --resource-group "$RESOURCE_GROUP" \
  --template-file "../shared/entra/dataverse-app-registration.bicep" \
  --name "dataverse-app-$(date +%s)" \
  -o none

# Get the deployment outputs
DEPLOYMENT_NAME=$(az deployment group list \
  --resource-group "$RESOURCE_GROUP" \
  --query "[?contains(name, 'dataverse-app')].name | [0]" -o tsv)

DEPLOY_OUT=$(az deployment group show \
  --resource-group "$RESOURCE_GROUP" \
  --name "$DEPLOYMENT_NAME" \
  --query "properties.outputs" -o json)

APP_ID=$(echo "$DEPLOY_OUT" | jq -r '.appId.value // empty')
DISPLAY_NAME=$(echo "$DEPLOY_OUT" | jq -r '.displayName.value // empty')

if [[ -z "$APP_ID" ]]; then
  print "❌ Failed to create Dataverse app registration" >&2
  print "$DEPLOY_OUT" >&2
  exit 1
fi

print "✅ App created: $DISPLAY_NAME"
print "   App (client) ID: $APP_ID"

# Create client secret for the app
print "🔐 Creating client secret..."
CLIENT_SECRET=$(az ad app credential reset --id "$APP_ID" --query password -o tsv)
if [[ -z "$CLIENT_SECRET" ]]; then
  print "❌ Failed to create client secret" >&2
  exit 1
fi

# Save to azd env
print "💾 Saving to azd environment..."
TENANT_ID=$(az account show --query tenantId -o tsv)
azd env set DATAVERSE_TENANT_ID "$TENANT_ID"
azd env set DATAVERSE_CLIENT_ID "$APP_ID"
azd env set DATAVERSE_CLIENT_SECRET "$CLIENT_SECRET"

# Optional: set a placeholder Dataverse environment URL if user provides one later
CURRENT_DV_URL=$(azd env get-value DATAVERSE_ENV_URL 2>/dev/null || true)
if [[ -z "$CURRENT_DV_URL" ]]; then
  print "ℹ️ Set your Dataverse environment URL when available, e.g.:"
  print "   azd env set DATAVERSE_ENV_URL https://<org>.crm.dynamics.com"
fi

print ""
print "⚠️ Next steps (manual in Dataverse Power Platform admin center):"
print "   1) Go to your Dataverse environment (https://admin.powerplatform.microsoft.com)"
print "   2) Settings > Users + permissions > Application users"
print "   3) + New app user > Add the App ID: $APP_ID"
print "   4) Assign appropriate security roles (e.g., System Administrator, System Customizer)"
print "   5) Set your Dataverse environment URL:"
print "      azd env set DATAVERSE_ENV_URL https://<your-org>.crm.dynamics.com"

print ""
print "ℹ️ App-only setup: No Azure AD admin consent required."
print "   Access is controlled by the Application User role in Dataverse."

print ""
print "🎉 Dataverse app registration ready!"

#!/bin/zsh

# Create Dataverse App Registration using Azure CLI directly
# Workaround for Microsoft Graph Bicep extension bug

set -euo pipefail

# Get script directory and navigate to azd project root
SCRIPT_DIR="${0:A:h}"
AZD_PROJECT_DIR="${SCRIPT_DIR}/.."

print "🚀 Creating Dataverse App Registration (Azure CLI)..."

# Verify dependencies
if ! command -v az &>/dev/null; then
  print "❌ Azure CLI is required but not installed." >&2
  exit 1
fi
if ! command -v azd &>/dev/null; then
  print "❌ Azure Developer CLI is required but not installed." >&2
  exit 1
fi

# Change to azd project directory
cd "$AZD_PROJECT_DIR"

# Get resource group for naming consistency
RESOURCE_GROUP=$(azd env get-value AZURE_RESOURCE_GROUP 2>/dev/null || true)
if [[ -z "$RESOURCE_GROUP" ]]; then
  print "❌ AZURE_RESOURCE_GROUP not found. Run 'azd provision' first." >&2
  exit 1
fi

# Generate unique suffix from resource group (same pattern as Bicep)
RANDOM_SUFFIX=$(echo -n "$RESOURCE_GROUP" | md5 | cut -c1-8)
APP_NAME="vequity-indexer-api-dataverse-${RANDOM_SUFFIX}"

print "📋 Using Resource Group: $RESOURCE_GROUP"
print "📝 App Name: $APP_NAME"

# Check if app already exists
EXISTING_APP=$(az ad app list --display-name "$APP_NAME" --query "[0].appId" -o tsv 2>/dev/null || true)

if [[ -n "$EXISTING_APP" ]]; then
  print "ℹ️ App already exists with ID: $EXISTING_APP"
  APP_ID="$EXISTING_APP"
else
  # Create the app registration (no permissions needed for app-only Dataverse)
  print "🧱 Creating app registration..."
  APP_ID=$(az ad app create \
    --display-name "$APP_NAME" \
    --sign-in-audience "AzureADMyOrg" \
    --query appId -o tsv)
  
  if [[ -z "$APP_ID" ]]; then
    print "❌ Failed to create app registration" >&2
    exit 1
  fi
  
  print "✅ App created: $APP_NAME"
  print "   App (client) ID: $APP_ID"
  
  # Create service principal
  print "🔧 Creating service principal..."
  az ad sp create --id "$APP_ID" -o none
fi

# Create client secret
print "🔐 Creating client secret..."
CLIENT_SECRET=$(az ad app credential reset --id "$APP_ID" --append --query password -o tsv)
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

# Optional: set a placeholder Dataverse environment URL
CURRENT_DV_URL=$(azd env get-value DATAVERSE_ENV_URL 2>/dev/null || true)
if [[ -z "$CURRENT_DV_URL" ]]; then
  print ""
  print "ℹ️ Set your Dataverse environment URL when available:"
  print "   azd env set DATAVERSE_ENV_URL https://<your-org>.crm.dynamics.com"
fi

print ""
print "⚠️ Next steps (manual in Dataverse Power Platform admin center):"
print "   1) Go to https://admin.powerplatform.microsoft.com"
print "   2) Select your environment > Settings > Users + permissions > Application users"
print "   3) + New app user > Add the App ID: $APP_ID"
print "   4) Assign security roles (e.g., System Administrator, System Customizer)"

print ""
print "ℹ️ App-only setup: No Azure AD admin consent required."
print "   Access is controlled by the Application User role in Dataverse."

print ""
print "🎉 Dataverse app registration ready!"

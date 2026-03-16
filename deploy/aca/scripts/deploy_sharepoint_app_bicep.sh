#!/bin/bash

# Create SharePoint App Registration using Bicep
# Follows the same pattern as the other app registrations

set -e

# Get script directory and navigate to azd project root
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
AZD_PROJECT_DIR="$SCRIPT_DIR/.."

echo "🚀 Creating SharePoint App Registration..."

# Check if required tools are available
if ! command -v az &> /dev/null; then
    echo "❌ Azure CLI is required but not installed."
    exit 1
fi

if ! command -v azd &> /dev/null; then
    echo "❌ Azure Developer CLI is required but not installed."
    exit 1
fi

# Change to azd project directory
cd "$AZD_PROJECT_DIR"

# Get current subscription and resource group
SUBSCRIPTION_ID=$(az account show --query id -o tsv)
RESOURCE_GROUP=$(azd env get-value AZURE_RESOURCE_GROUP 2>/dev/null || echo "")

if [ -z "$RESOURCE_GROUP" ]; then
    echo "❌ AZURE_RESOURCE_GROUP not found. Please run 'azd provision' first."
    exit 1
fi

echo "📋 Using:"
echo "   Subscription: $SUBSCRIPTION_ID"
echo "   Resource Group: $RESOURCE_GROUP"

# Deploy the SharePoint app registration
echo "Creating SharePoint app registration via Bicep..."
DEPLOYMENT_OUTPUT=$(az deployment group create \
    --resource-group "$RESOURCE_GROUP" \
    --template-file "../shared/entra/sharepoint-app-registration.bicep" \
    --query "properties.outputs" -o json)

# Extract outputs
APP_ID=$(echo "$DEPLOYMENT_OUTPUT" | jq -r '.appId.value')
DISPLAY_NAME=$(echo "$DEPLOYMENT_OUTPUT" | jq -r '.displayName.value')

if [ "$APP_ID" = "null" ] || [ -z "$APP_ID" ]; then
    echo "❌ Failed to create SharePoint app registration"
    exit 1
fi

echo "✅ SharePoint App Registration created successfully!"
echo "   App ID: $APP_ID"
echo "   Display Name: $DISPLAY_NAME"

# Create client secret
echo "Creating client secret..."
CLIENT_SECRET=$(az ad app credential reset --id "$APP_ID" --query password -o tsv)

if [ -z "$CLIENT_SECRET" ]; then
    echo "❌ Failed to create client secret"
    exit 1
fi

# Set environment variables in azd
echo "Setting environment variables..."
azd env set SHAREPOINT_TENANT_ID "$(az account show --query tenantId -o tsv)"
azd env set SHAREPOINT_CLIENT_ID "$APP_ID"
azd env set SHAREPOINT_CLIENT_SECRET "$CLIENT_SECRET"

# Set default SharePoint site URL if not already set
CURRENT_SITE_URL=$(azd env get-value SHAREPOINT_SITE_URL 2>/dev/null || echo "")
if [ -z "$CURRENT_SITE_URL" ]; then
    azd env set SHAREPOINT_SITE_URL "https://vequity.sharepoint.com/sites/veq-prop-doc-portal"
fi

# Get indexer URL to construct webhook URL
INDEXER_URI=$(azd env get-value INDEXER_URI 2>/dev/null || echo "")
if [ -n "$INDEXER_URI" ]; then
    WEBHOOK_URL="$INDEXER_URI/api/sharepoint/webhook/notification"
    echo "   Webhook URL: $WEBHOOK_URL"
    echo "   (Configure this URL in SharePoint when setting up webhooks)"
fi

echo ""
echo "✅ Environment variables set:"
echo "   SHAREPOINT_TENANT_ID=$(azd env get-value SHAREPOINT_TENANT_ID)"
echo "   SHAREPOINT_CLIENT_ID=$APP_ID"
echo "   SHAREPOINT_CLIENT_SECRET=[HIDDEN]"
echo "   SHAREPOINT_SITE_URL=$(azd env get-value SHAREPOINT_SITE_URL)"

echo ""
echo "⚠️  IMPORTANT NEXT STEPS:"
echo "   1. Grant admin consent in Azure Portal:"
echo "      - Go to Azure AD > App registrations > $DISPLAY_NAME"
echo "      - Click 'API permissions' > 'Grant admin consent'"
echo "   2. Required permissions:"
echo "      - Sites.ReadWrite.All (Application permission)"
echo "      - Files.ReadWrite.All (Application permission)"

echo ""
echo "🎉 SharePoint app registration setup complete!"
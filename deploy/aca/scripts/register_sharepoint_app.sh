#!/usr/bin/env bash
# Bash script to call the Python Azure AD app registration script for SharePoint integration
echo "Setting up SharePoint app registration..."


AZURE_TENANT_ID=$(azd env get-value AZURE_TENANT_ID)
output=$(azd env get-values)
while IFS= read -r line; do
  if [[ ! $line == *"="* ]]; then
    continue
  fi
  name=$(echo "$line" | cut -d '=' -f 1)
  value=$(echo "$line" | cut -d '=' -f 2 | sed 's/^"//;s/"$//')
  export "$name"="$value"
done <<< "$output"

APP_NAME="vequity-indexer-api"
REPLY_URL="${INDEXER_URI:-https://vequity-indexer-api}"

if [ -z "$AZURE_TENANT_ID" ]; then
  echo "AZURE_TENANT_ID is not set. Please set it and retry."
  exit 1
fi


python3 /Users/farisshatat/repos/vequity-ai-search/deploy/aca/scripts/register_sharepoint_app.py
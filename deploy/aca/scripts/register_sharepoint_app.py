#!/usr/bin/env python3
"""
Script to automate Azure AD app registration for SharePoint integration using Python and os.getenv.
Requires: Azure CLI installed and logged in, python-dotenv installed.
"""
import os
import subprocess


APP_NAME = "vequity-indexer-api"
TENANT_ID = os.getenv("AZURE_TENANT_ID")
REPLY_URL = os.getenv("INDEXER_URI", "https://vequity-indexer-api")

if not TENANT_ID:
    print("AZURE_TENANT_ID not found in environment.")
    exit(1)

print(f"Checking if Azure AD app exists: {APP_NAME}")
# Check if app already exists
check_result = subprocess.run([
    "az", "ad", "app", "list",
    "--filter", f"displayName eq '{APP_NAME}'",
    "--query", "[0].appId", "-o", "tsv"
], capture_output=True, text=True)

if check_result.returncode == 0 and check_result.stdout.strip():
    app_id = check_result.stdout.strip()
    print(f"App already exists with appId: {app_id}")
else:
    print(f"Registering new Azure AD app: {APP_NAME}")
    result = subprocess.run([
        "az", "ad", "app", "create",
        "--display-name", APP_NAME,
        "--web-redirect-uris", REPLY_URL,
        "--query", "appId", "-o", "tsv"
    ], capture_output=True, text=True)
    
    if result.returncode != 0:
        print("Failed to register app:", result.stderr)
        exit(1)
    
    app_id = result.stdout.strip()
    print(f"App registered with appId: {app_id}")

print(f"Creating service principal for appId: {app_id}")
# Check if service principal already exists
sp_check = subprocess.run(
    ["az", "ad", "sp", "list", "--filter", f"appId eq '{app_id}'", "-o", "tsv"],
    capture_output=True, text=True
)
if sp_check.returncode == 0 and sp_check.stdout.strip():
    print("Service principal already exists. Skipping creation.")
else:
    sp_result = subprocess.run(["az", "ad", "sp", "create", "--id", app_id])
    if sp_result.returncode != 0:
        print("Failed to create service principal.")
        exit(1)

# Check if permissions already exist (to avoid errors when re-running script)
print("Checking/adding Microsoft Graph permissions (Sites.ReadWrite.All, Files.ReadWrite.All)")
perm_result = subprocess.run([
    "az", "ad", "app", "permission", "add",
    "--id", app_id,
    "--api", "00000003-0000-0000-c000-000000000000",
    "--api-permissions", "9492366f-7969-46a4-8d15-ed1a20078fff=Role", "75359482-378d-4052-8f01-80520e7db3cd=Role"
], capture_output=True, text=True)
if perm_result.returncode != 0:
    # Permission might already exist, which is fine
    if "already exists" in perm_result.stderr or "Permission being added already exists" in perm_result.stderr:
        print("Permissions already exist - skipping")
    else:
        print("Failed to add permissions:", perm_result.stderr)
        exit(1)
else:
    print("Permissions added successfully")

print("Creating/updating client secret for the app")
# Reset credentials to get a new secret (this will invalidate old secrets)
secret_result = subprocess.run([
    "az", "ad", "app", "credential", "reset",
    "--id", app_id,
    "--query", "password", "-o", "tsv"
], capture_output=True, text=True)

if secret_result.returncode != 0:
    print("Failed to create client secret:", secret_result.stderr)
    exit(1)

client_secret = secret_result.stdout.strip()
print("Client secret created/updated successfully")

print("Granting admin consent for permissions (requires admin privileges)")
subprocess.run(["az", "ad", "app", "permission", "grant", "--id", app_id, "--api", "00000003-0000-0000-c000-000000000000", "--scope", "Sites.ReadWrite.All"])
subprocess.run(["az", "ad", "app", "permission", "grant", "--id", app_id, "--api", "00000003-0000-0000-c000-000000000000", "--scope", "Files.ReadWrite.All"])

print("Setting AZD environment variables")
# Set the environment variables in AZD
subprocess.run(["azd", "env", "set", "SHAREPOINT_TENANT_ID", TENANT_ID])
subprocess.run(["azd", "env", "set", "SHAREPOINT_CLIENT_ID", app_id])
subprocess.run(["azd", "env", "set", "SHAREPOINT_CLIENT_SECRET", client_secret])
# Set default SharePoint site URL (can be overridden manually)
subprocess.run(["azd", "env", "set", "SHAREPOINT_SITE_URL", "https://vequity.sharepoint.com/sites/veq-prop-doc-portal"])

# Automatically construct webhook notification URL from indexer URI
print("Setting up SharePoint webhook notification URL")
indexer_uri_result = subprocess.run(["azd", "env", "get-value", "INDEXER_URI"], capture_output=True, text=True)
if indexer_uri_result.returncode == 0 and indexer_uri_result.stdout.strip():
    indexer_uri = indexer_uri_result.stdout.strip()
    # Convert internal URI to external URI for webhook accessibility
    external_indexer_uri = indexer_uri.replace(".internal.", ".")
    webhook_url = f"{external_indexer_uri}/api/sharepoint/webhook/notification"
    subprocess.run(["azd", "env", "set", "SHAREPOINT_WEBHOOK_NOTIFICATION_URL", webhook_url])
    print(f"Webhook notification URL set to: {webhook_url}")
else:
    print("Warning: Could not retrieve INDEXER_URI. Webhook URL not set automatically.")

print(f"✅ SharePoint App registration complete!")
print(f"   App ID: {app_id}")
print(f"   Tenant ID: {TENANT_ID}")
print(f"   Client Secret: {'*' * len(client_secret)}")
print(f"✅ AZD environment variables set:")
print(f"   SHAREPOINT_TENANT_ID={TENANT_ID}")
print(f"   SHAREPOINT_CLIENT_ID={app_id}")
print(f"   SHAREPOINT_CLIENT_SECRET=[HIDDEN]")
print(f"   SHAREPOINT_SITE_URL=https://vequity.sharepoint.com/sites/veq-prop-doc-portal")

# Display webhook URL if set
webhook_result = subprocess.run(["azd", "env", "get-value", "SHAREPOINT_WEBHOOK_NOTIFICATION_URL"], capture_output=True, text=True)
if webhook_result.returncode == 0 and webhook_result.stdout.strip():
    print(f"   SHAREPOINT_WEBHOOK_NOTIFICATION_URL={webhook_result.stdout.strip()}")
print("")
print("⚠️  You may need to grant admin consent in the Azure Portal for these permissions:")
print("   - Sites.ReadWrite.All")
print("   - Files.ReadWrite.All")

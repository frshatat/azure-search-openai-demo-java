from azure.core.credentials import AzureKeyCredential
from azure.search.documents import SearchClient
from azure.search.documents.indexes import SearchIndexClient
from azure.search.documents.indexes.models import SearchIndex

# --- CONFIG ---
SEARCH_SERVICE_NAME = "gptkb-tqjosusnulf4y"
INDEX_NAME = "gptkb-index"
ADMIN_KEY = "XXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX"

# Create SearchClient
endpoint = f"https://{SEARCH_SERVICE_NAME}.search.windows.net/"
search_client = SearchClient(endpoint=endpoint, index_name=INDEX_NAME, credential=AzureKeyCredential(ADMIN_KEY))

# Step 1: Get all document keys (assuming your key field is 'id')
all_keys = []
results = search_client.search(search_text="*", select="id")  # fetch all documents, only the 'id' field
for doc in results:
    all_keys.append(doc["id"])

if not all_keys:
    print("Index is already empty.")
else:
    print(f"Found {len(all_keys)} documents. Deleting in batches...")

    # Step 2: Delete in batches (Azure recommends <=1000 per batch)
    BATCH_SIZE = 1000

    for i in range(0, len(all_keys), BATCH_SIZE):
        batch_keys = all_keys[i:i+BATCH_SIZE]
        # Create delete documents - each document just needs the key field marked for deletion
        delete_documents = [{"@search.action": "delete", "id": k} for k in batch_keys]
        
        result = search_client.upload_documents(documents=delete_documents)
        print(f"Deleted batch {i // BATCH_SIZE + 1} / {(len(all_keys)-1)//BATCH_SIZE + 1}")

print("Index purge completed.")
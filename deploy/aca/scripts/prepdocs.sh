 #!/bin/sh

echo ""
echo "Loading azd .env file from current environment"
echo ""

while IFS='=' read -r key value; do
    value=$(echo "$value" | sed 's/^"//' | sed 's/"$//')
    export "$key=$value"
done <<EOF
$(azd env get-values)
EOF


echo 'Building java indexer'
mvn package -f ../../app/indexer/pom.xml

# echo 'Running the java indexer vequity-indexer-cli.jar'
# java -jar /Users/farisshatat/repos/vequity-ai-search/app/indexer/vequity-cli/target/vequity-indexer-cli.jar '../../data' --verbose --searchservice "$AZURE_SEARCH_SERVICE"  --openai-service-name "$AZURE_OPENAI_SERVICE"  --openai-emb-deployment "$AZURE_OPENAI_EMB_DEPLOYMENT"  --index "$AZURE_SEARCH_INDEX" --document-intelligent-service "$AZURE_DOCUMENT_INTELLIGENCE_SERVICE" --embedding-dimensions "$AZURE_OPENAI_EMB_DIMENSIONS" --indexer-url "$INDEXER_URI"  upload

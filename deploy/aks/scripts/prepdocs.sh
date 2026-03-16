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


# Commented out since storage infrastructure was removed
# The Java indexer CLI requires storage account parameters which are no longer available
echo 'Skipping java indexer execution - storage infrastructure removed'
echo 'To manually run indexer later, you will need to:'
echo '1. Add storage account back to infrastructure, OR'
echo '2. Update the Java CLI to work without storage, OR' 
echo '3. Use alternative document indexing method'

# echo 'Building java indexer'
# mvn package -f ../../app/indexer/pom.xml

# echo 'Running the java indexer vequity-indexer-cli.jar'
# java -jar ../../app/indexer/vequity-cli/target/vequity-indexer-cli.jar '../../data' --verbose --searchservice "$AZURE_SEARCH_SERVICE"  --openai-service-name "$AZURE_OPENAI_SERVICE"  --openai-emb-deployment "$AZURE_OPENAI_EMB_DEPLOYMENT"  --index "$AZURE_SEARCH_INDEX" --document-intelligent-service "$AZURE_DOCUMENT_INTELLIGENCE_SERVICE"  upload
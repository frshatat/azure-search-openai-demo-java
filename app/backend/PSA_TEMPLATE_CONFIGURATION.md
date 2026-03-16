# PSA Template Configuration Guide

## Overview

This configuration enables the system to automatically detect PSA (Purchase and Sale Agreement) template requests and handle them with property-specific data filtering to prevent hallucination.

## Features

1. **Automatic PSA Detection**: Detects when users request PSA templates using keywords
2. **Property Address Extraction**: Extracts property addresses from user requests
3. **Strict Document Filtering**: Only uses documents related to the specific property
4. **Template-Specific Responses**: Uses PSA Template 2 as the base template
5. **Anti-Hallucination**: Prevents using data from unrelated properties

## Configuration

### Application Properties

The following properties have been added to `application.properties`:

```properties
# PSA Template Configuration
app.psa.defaultTemplateId=PSA Template 2
app.psa.templateIndex=template
app.psa.enableStrictPropertyMatching=true
app.psa.propertyAddressFields=property_address,address,property_location
app.psa.propertyFilenamePatterns=*address*,*property*,*location*
app.psa.psaRequestKeywords=psa template,purchase and sale agreement,purchase agreement template,psa document,purchase sale agreement
```

### Configuration Options

- `defaultTemplateId`: The template ID to use (PSA Template 2)
- `templateIndex`: Index name for templates ("template")
- `enableStrictPropertyMatching`: Enable/disable strict property matching
- `propertyAddressFields`: Metadata fields to check for property addresses
- `propertyFilenamePatterns`: Filename patterns that indicate property documents
- `psaRequestKeywords`: Keywords that trigger PSA template handling

## How It Works

### 1. Request Detection

When a user makes a request, the system checks if it contains PSA-related keywords:
- "psa template"
- "purchase and sale agreement"
- "purchase agreement template"
- "psa document"
- "purchase sale agreement"

### 2. Property Address Extraction

The system attempts to extract property addresses from the user's request using regex patterns:
- Street addresses (e.g., "123 Main Street")
- Property references (e.g., "property at 456 Oak Ave")
- Address labels (e.g., "address: 789 Pine Rd")

### 3. Document Filtering

When PSA template is requested, the system filters documents to only include:
- Documents with filenames containing property indicators (*address*, *property*, *location*)
- Documents with metadata fields containing the extracted property address
- Documents where the property address appears in the filename or metadata

### 4. Template Generation

The specialized `PSATemplateAgent` is used to:
- Use PSA Template 2 as the base
- Fill template fields with property-specific data
- Indicate "TO BE FILLED" for missing information
- Cite sources for all information used

## Usage Examples

### Example 1: PSA Template Request with Property Address

**User Request:**
```
I need a PSA template for the property at 123 Main Street, Boston MA
```

**System Behavior:**
1. Detects PSA template request
2. Extracts property address: "123 Main Street, Boston MA"
3. Filters documents to only those related to 123 Main Street
4. Uses PSA Template 2 to generate response
5. Fills template with property-specific data only

### Example 2: PSA Template Request without Specific Address

**User Request:**
```
Can you help me with a purchase and sale agreement template?
```

**System Behavior:**
1. Detects PSA template request
2. No specific property address found
3. Uses generic property filtering
4. Uses PSA Template 2 to generate response
5. Indicates fields that need to be filled

## Key Benefits

1. **Prevents Hallucination**: Only uses documents related to the requested property
2. **Template Consistency**: Always uses PSA Template 2 for consistency
3. **Data Accuracy**: Filters out unrelated property information
4. **Source Attribution**: Cites sources for all information used
5. **Flexible Matching**: Works with various address formats and references

## Development Notes

### New Classes Added

1. `PSATemplateConfiguration`: Configuration properties for PSA handling
2. `PSATemplateService`: Service for PSA detection and property matching
3. `PSATemplateAgent`: Specialized agent for PSA template generation

### Modified Classes

1. `Langchain4JChatFlow`: Enhanced to use PSA-specific logic when detected
2. `application.properties`: Added PSA configuration properties

### Integration Points

- The system integrates seamlessly with existing chat flow
- PSA requests are handled transparently without breaking existing functionality
- Standard chat requests continue to work as before

## Testing

To test the PSA template functionality:

1. Send a request containing PSA keywords
2. Include a property address in the request
3. Verify that only property-related documents are used in the response
4. Check that PSA Template 2 is referenced in the response
5. Ensure source citations are included

## Customization

To customize the PSA template behavior:

1. Modify keywords in `app.psa.psaRequestKeywords`
2. Adjust property matching patterns in `app.psa.propertyFilenamePatterns`
3. Update metadata fields in `app.psa.propertyAddressFields`
4. Change the default template in `app.psa.defaultTemplateId`
# Vequity AI Search - Copilot Instructions

## Project Overview

Vequity AI Search is a **RAG (Retrieval Augmented Generation) chat application** that enables employees to ask questions about property details, leases, compliance, and business data.

**Core Architecture:**
- **Frontend**: React 18 + TypeScript SPA with Vite (Office 365 Fluent UI)
- **Backend API**: Spring Boot 3.3.2 (Java 17) orchestrating chat flow via Langchain4J
- **Indexer**: Spring Boot (Java 17) microservice for document ingestion and embedding
- **Data Layer**: Azure AI Search (vector/hybrid/semantic search), Azure OpenAI (gpt-4o-mini), Azure Document Intelligence (text extraction)
- **State**: Azure CosmosDB (chat history), Azure Blob Storage (documents)
- **Auth**: EntraID/Microsoft Entra with MSAL
- **Deployment**: Azure Container Apps (ACA) or Azure Kubernetes Service (AKS)

---

## Build & Test Commands

### Frontend (`app/frontend/`)
```bash
npm install              # Install dependencies
npm run dev             # Start dev server (Vite) on http://127.0.0.1:5173
npm run build           # Production build (TypeScript check + Vite build)
npm run preview         # Preview production build
```
- **Node requirement**: >= 20.0.0
- **Key files**: `vite.config.ts`, `tsconfig.json`, `src/index.tsx` (entry point)
- **Built files**: Merged into `app/backend/src/main/resources/static` for Spring Boot serving

### Backend API (`app/backend/`)
```bash
mvn clean package       # Build JAR (includes static frontend assets)
mvn test               # Run unit tests
mvn spring-boot:run    # Run locally (port 8080)
```
- **Spring Boot version**: 3.3.2
- **Java version**: 17
- **Key class**: `ChatController` (REST chat endpoints)
- **Config**: `application.yml` - OAuth2/JWT, Swagger UI at `/swagger-ui.html`

### Indexer (`app/indexer/`)
```bash
cd app/indexer
mvn clean package       # Build (multi-module: vequity-core + vequity-indexer-api)
mvn test               # Run tests
```
- **Multi-module project**: `vequity-core/` (shared logic), `vequity-indexer-api/` (REST API)
- **Java version**: 17
- **Function support**: Can run as Azure Function (see deploy/aca/ azure.yaml)

### Azure Functions (Local)
```bash
cd app/indexer/functions/target/azure-functions/indexer-blob-processor
func host start         # Start Azure Functions runtime
```
- **Requires**: Azure Functions Core Tools (`func` command)
- **Pre-required task**: `package (functions)` Maven build

---

## Project Structure

```
vequity-ai-search/
├── app/
│   ├── backend/              # Spring Boot API (chat logic, chat history, search)
│   │   ├── src/main/java/com/vequity/openai/rag/
│   │   │   ├── chat/langchain4j/       # Langchain4J chat flow
│   │   │   ├── config/                 # Spring configs, security, Langchain4J setup
│   │   │   ├── service/                # Azure AI Search service layer
│   │   │   ├── history/                # Chat history (CosmosDB/LocalDB)
│   │   │   └── approaches/             # RAG options (retrieval strategies)
│   │   ├── src/main/resources/static/  # Frontend built files (after npm build)
│   │   └── target/classes/             # Compiled classes
│   │
│   ├── frontend/             # React + TypeScript SPA
│   │   ├── src/
│   │   │   ├── index.tsx              # Entry point
│   │   │   ├── components/            # Reusable React components
│   │   │   ├── pages/                 # Page components
│   │   │   ├── api/                   # Service layer (API calls to backend)
│   │   │   ├── authConfig.ts          # MSAL configuration
│   │   │   └── i18n/                  # Internationalization
│   │   ├── vite.config.ts             # Vite build config
│   │   └── tsconfig.json              # TypeScript compiler options
│   │
│   └── indexer/              # Document indexing microservice
│       ├── vequity-core/              # Shared indexing logic (Langchain4J pipeline)
│       ├── vequity-indexer-api/       # REST API + event handlers for document ingestion
│       ├── functions/                 # Azure Functions wrapper (optional)
│       └── pom.xml                    # Parent Maven POM
│
├── deploy/
│   ├── aca/                  # Azure Container Apps deployment (production recommended)
│   │   ├── azure.yaml        # Azure Developer CLI manifest
│   │   ├── compose.yaml      # Docker Compose for local testing
│   │   └── infra/            # Bicep templates for ACA infrastructure
│   ├── aks/                  # Azure Kubernetes Service deployment
│   │   ├── azure.yaml
│   │   ├── compose.yaml
│   │   └── infra/            # Bicep templates for AKS infrastructure
│   └── shared/               # Shared Bicep modules (search, AI, monitoring, etc.)
│
├── docs/
│   ├── aca/README-ACA.md     # ACA deployment guide
│   ├── aks/README-AKS.md     # AKS deployment guide
│   └── app-service/README-App-Service.md
│
├── evals/                    # Evaluation & testing scripts for RAG quality
│   ├── evaluate.py
│   ├── generate_ground_truth.py
│   └── safety_evaluation.py
│
└── azure-pipelines.yml       # GitHub Actions CI/CD pipeline
```

---

## Development Workflow

### Prerequisites
- **Java 17** (backend & indexer)
- **Node >=20.0.0** (frontend with npm)
- **Maven 3.8+** (build Java projects)
- *Optional*: Docker, Azure CLI, GitHub Copilot extensions

### Local Development Setup
1. **Clone & navigate**:
   ```bash
   cd vequity-ai-search
   ```

2. **Frontend setup & dev**:
   ```bash
   cd app/frontend
   npm install && npm run dev   # Runs on http://127.0.0.1:5173
   ```

3. **Backend setup & run**:
   ```bash
   cd app/backend
   mvn clean package
   mvn spring-boot:run          # Runs on http://localhost:8080, serves frontend static files via nginx proxy
   ```

4. **Indexer (if testing ingestion)**:
   ```bash
   cd app/indexer
   mvn clean package
   ```

### Key Configuration Files
- **Backend**: `app/backend/src/main/resources/application.yml` - OAuth2/JWT, Azure services
- **MSAL Auth**: `app/frontend/src/authConfig.ts` - Azure Entra ID integration
- **RAG Strategy**: `app/backend/src/main/java/com/vequity/openai/rag/approaches/RAGOptions.java`
- **Indexer Config**: `app/indexer/vequity-indexer-api/src/main/resources/application.yml` - document parsing, embedding models

---

## Architectural Patterns & Conventions

### Langchain4J RAG Implementation
- **Backend Chat Flow**: `Langchain4JChatFlow.java` - Uses Langchain4J to orchestrate LLM interactions
  - Retrieval: Queries Azure AI Search for relevant documents
  - Generation: Passes retrieved context to Azure OpenAI
  - Retrieval strategies: vector, full-text, hybrid, semantic search (configurable in `RAGOptions.java`)

- **Indexer Pipeline**: `Langchain4JIndexingPipeline.java` - Processes documents end-to-end
  - Load: Document loaders for PDF, HTML, Markdown, Office formats
  - Parse: Azure Document Intelligence (OCR for tables/images) or Langchain4J parsers
  - Chunk: Document chunking for RAG (configurable overlap, size)
  - Embed: Uses configured embedding model (Azure OpenAI embeddings)
  - Store: Inserts vectors + metadata into Azure AI Search index

### Azure Service Integration
- **Azure AI Search**: Stores document embeddings & metadata. Query via `AzureAISearchService.java`
- **Azure OpenAI**: LLM calls (gpt-4o-mini). Configured in `Langchain4JConfiguration.java`
- **Document Intelligence**: Extracts structured text from PDF (tables, forms, images)
- **Azure Blob Storage**: Staging/default containers for document uploads
- **Azure Service Bus**: Async event notifications for document ingestion
- **CosmosDB**: Persists chat conversation history
- **Application Insights**: Monitoring & diagnostics (via Spring integration)

### Code Organization
- **Backend Controllers**: `ChatController`, `IndexController` - REST endpoints (streaming & async)
- **Service Layer**: `AzureAISearchService`, `ChatHistoryService` - Business logic
- **Configuration**: Spring @Configuration classes handle Azure SDK clients, security, Langchain4J
- **Spring Security**: OAuth2 resource server validation via JWT (EntraID jwks)
- **Swagger API Docs**: Auto-generated at `/swagger-ui.html` (Spring OpenAPI)

---

## Testing & Evaluation

### Unit Tests
- **Backend**: `app/backend/src/test/` - JUnit + Mockito
- **Indexer**: `app/indexer/*/src/test/` - JUnit + Mockito
- Run: `mvn test` in respective module

### RAG Evaluation & Safety Tests
- **Scripts**: `evals/evaluate.py`, `evals/safety_evaluation.py`
- **Ground Truth**: `evals/ground_truth.jsonl` - Expected Q&A for baseline comparison
- **Purpose**: Evaluate retrieval quality & LLM response safety (no harmful/jailbreak content)

---

## Deployment Options

### Azure Container Apps (Recommended)
- **Guide**: [docs/aca/README-ACA.md](../docs/aca/README-ACA.md)
- **Infrastructure**: Bicep templates in `deploy/aca/infra/`
- **Deployment**: `azd up` or GitHub Actions CI/CD
- **Includes**: Container registry, container apps for frontend/backend/indexer, event grid, service bus

### Azure Kubernetes Service
- **Guide**: [docs/aks/README-AKS.md](../docs/aks/README-AKS.md)
- **Infrastructure**: Bicep + Helm in `deploy/aks/infra/`
- **Deployment**: Kubectl manifests in `app/*/manifests/`

### Local Testing
```bash
cd deploy/aca
docker-compose up   # Requires Docker; runs local versions of services
```

---

## Key Conventions & Best Practices

### Java/Maven
- **Build format**: Multi-module Maven projects; parent `pom.xml` manages versions
- **Compiler**: Java 17, Maven Compiler Plugin 3.11.0, target `ES2020` TypeScript
- **Code Quality**: 
  - Spotless (Google Java Format) enforced
  - SpotBugs for static analysis
  - NullAway for null-safety checks
- **Versions pinned** in `pom.xml` properties (see backend/indexer pom.xml)
- **Azure SDK version**: 1.2.33 (indexer), Spring Cloud Azure 5.14.0 (backend)

### TypeScript/React
- **Target**: ESNext, strict mode enabled
- **Module format**: ES modules
- **Build tool**: Vite (fast dev builds)
- **React Router**: v6 for page navigation
- **i18n**: i18next for multi-language support
- **UI Framework**: Fluent UI v9 (Microsoft's design system)

### Microservices Communication
- **REST APIs**: Spring Boot controllers with streaming support (`@RequestParam long timeout`)
- **Async events**: Service Bus messages for indexing triggers
- **CORS**: Handled via nginx reverse proxy in ACA, Ingress in AKS

### Deployment Artifacts
- **Frontend**: Built to `backend/src/main/resources/static` auto-served by Spring Boot
- **Container Images**: Dockerfiles in `app/backend`, `app/frontend`, `app/indexer`
- **Infrastructure as Code**: Bicep files (no Terraform; prefer Bicep for Azure)

---

## Common Pitfalls & Troubleshooting

### Build Issues
- **Maven cache stale**: Run `mvn clean -U` to update snapshots from repositories
- **Node version mismatch**: Ensure `node --version` is >=20.0.0
- **Frontend build fails**: Delete `node_modules/` and `.vite/`, re-run `npm install && npm run build`

### Authentication & Security
- **JWT validation fails**: Check `AZURE_AUTH_TENANT_ID`, `AZURE_SERVER_APP_ID`, `AZURE_CLIENT_APP_ID` env vars
- **CORS errors**: Ensure nginx is configured as reverse proxy (ACA) or Ingress (AKS)
- **KeyVault secrets**: Retrieve via Spring `@Value("${key.vault.secret-name}")` or Azure SDK

### Runtime Issues
- **Search queries empty**: Check `RAGOptions.java` retrieval strategy; verify index exists in Azure AI Search
- **Chat history missing**: CosmosDB connection string or local DB fallback not configured
- **Document ingestion hangs**: Service Bus or Event Grid connectivity issue; check Azure resource logs
- **Function timeouts**: Default timeout may be too low; adjust in `application.yml`

### Docker Building
- **Image layer caching**: Multi-stage Dockerfiles in `app/*/Dockerfile`; ensure dependency layers are stable
- **ARM64 (M-series Mac)**: Builds include ARM64 support; use `docker buildx` for cross-platform builds

---

## Useful Resources & References

- **Langchain4J**: [https://docs.langchain4j.dev/](https://docs.langchain4j.dev/rag)
- **Azure OpenAI Java SDK**: [https://learn.microsoft.com/en-us/java/api/overview/azure/ai-openai-readme](https://learn.microsoft.com/en-us/java/api/overview/azure/ai-openai-readme)
- **Azure AI Search**: [RAG Overview](https://learn.microsoft.com/en-us/azure/search/retrieval-augmented-generation-overview)
- **Spring Boot 3**: [https://spring.io/projects/spring-boot](https://spring.io/projects/spring-boot)
- **Vite**: [https://vitejs.dev/](https://vitejs.dev/)
- **React 18**: [https://react.dev/](https://react.dev/)

---

## Agent-Specific Guidance

When assisting with code changes:

1. **Frontend (React/TypeScript)**:
   - Use component patterns from `src/components/` as reference
   - Respect TypeScript strict mode
   - Ensure i18n keys are added for multi-language support
   - Run `npm run build` after changes to verify TypeScript compilation

2. **Backend (Spring Boot/Java)**:
   - New endpoints should be RESTful and documented with Swagger annotations
   - Use `.yml` configuration over `@Value` annotations when possible
   - Integrate with `ChatHistoryService` for chat persistence
   - Langchain4J chains belong in dedicated methods in `Langchain4JChatFlow`

3. **Indexer (Document Processing)**:
   - Document loaders go in `LoaderProviderFactory`
   - Parsers in `DefaultDocumentParserProvider`
   - Embedding models configured in `EmbeddingModelProviderFactory`
   - Test with sample documents in `evals/` before production

4. **Infrastructure & Deployment**:
   - Use Bicep for new Azure resources (no ARM JSON or Terraform)
   - Keep infrastructure modular (share common modules in `deploy/shared/`)
   - Test locally with `docker-compose` before cloud deployment

---

**Last Updated**: 2025-01-01 | **Java Version**: 17 | **Node Version**: >=20.0.0

# Chatbot Microservice — RAG with Vector Search

A Spring Boot microservice that implements **Retrieval-Augmented Generation (RAG)**. Upload documents, have them chunked, embedded, and indexed into Elasticsearch, then ask questions — the answers are grounded in your documents.

## Architecture

```
User ──► Document Upload ──► Text Extraction ──► Chunking ──► Embedding ──► Elasticsearch (vector index)
                                                                                │
User ──► Chat Query ──────► Embedding ──► Vector Search (top-K) ──► Context Assembly ──► AI Provider ──► Answer
```

## Tech Stack

| Component | Technology |
|---|---|
| Runtime | Java 17, Spring Boot 3.2.5 |
| Vector Store | Elasticsearch 8.13.4 (dense vector with cosine similarity) |
| Embeddings | Gemini `gemini-embedding-001` (768-dim) |
| AI Providers | Gemini, OpenAI, Ollama (pluggable) |
| Document Parsing | Apache PDFBox (PDF), Apache POI (DOCX), plain text (TXT, MD) |
| Build | Maven |
| Containerization | Docker Compose |

## Quick Start

### Prerequisites

- Java 17+
- Docker & Docker Compose (for Elasticsearch)
- A Gemini API key (or OpenAI / Ollama)

### 1. Start Elasticsearch

```bash
docker compose up elasticsearch-vector -d
```

### 2. Set your API key

**PowerShell:**
```powershell
$env:GEMINI_API_KEY="your-gemini-api-key"
```

**CMD:**
```cmd
set GEMINI_API_KEY=your-gemini-api-key
```

### 3. Run the service

```bash
mvn spring-boot:run
```

The service starts on **http://localhost:8080**.

### 4. Or run everything with Docker Compose

```bash
set GEMINI_API_KEY=your-gemini-api-key
docker compose up --build
```

## API Reference

### Upload a Document

Chunks the document, generates embeddings, and indexes into Elasticsearch.

```bash
curl -X POST http://localhost:8080/api/v1/documents/upload \
  -F "file=@/path/to/document.pdf"
```

**Supported formats:** `.pdf`, `.docx`, `.txt`, `.md`

**Chunking defaults:** 500 characters per chunk, 50 character overlap (configurable via `chatbot.rag.*`).

**Response:**
```json
{
  "fileName": "document.pdf",
  "fileType": "pdf",
  "fileSize": 102400,
  "totalChunksCreated": 12,
  "status": "SUCCESS",
  "message": "Document successfully processed and indexed into vector database."
}
```

### Chat / Query

Sends your question with retrieved context to the AI provider.

```bash
curl -X POST http://localhost:8080/api/v1/chat/query \
  -H "Content-Type: application/json" \
  -d '{
    "query": "What does the uploaded document say about X?",
    "topK": 4
  }'
```

**Response:**
```json
{
  "answer": "Based on the document, ...",
  "sourceDocuments": [
    {
      "fileName": "document.pdf",
      "content": "Relevant chunk of text...",
      "score": 0.92
    }
  ],
  "aiProvider": "gemini"
}
```

### Health Check

```bash
curl http://localhost:8080/api/v1/health
```

## Configuration

All settings in [`src/main/resources/application.yml`](src/main/resources/application.yml):

| Environment Variable | Default | Description |
|---|---|---|
| `PORT` | `8080` | Server port |
| `ELASTICSEARCH_URIS` | `http://localhost:9200` | Elasticsearch connection |
| `AI_PROVIDER` | `gemini` | Active AI provider (`gemini`, `openai`, `ollama`) |
| `GEMINI_API_KEY` | — | Gemini API key |
| `GEMINI_CHAT_MODEL` | `gemini-1.5-flash` | Gemini chat model |
| `GEMINI_EMBEDDING_MODEL` | `gemini-embedding-001` | Gemini embedding model |
| `OPENAI_API_KEY` | — | OpenAI API key |
| `OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama server URL |

### RAG Settings (in `application.yml`)

```yaml
chatbot:
  rag:
    chunk-size: 500      # Characters per chunk
    chunk-overlap: 50    # Overlap between chunks
    top-k: 4             # Number of chunks to retrieve
```

## Project Structure

```
src/
├── main/
│   ├── java/com/chatbot/
│   │   ├── ChatbotApplication.java          # Entry point
│   │   ├── config/
│   │   │   ├── ElasticsearchConfig.java     # ES client bean
│   │   │   ├── PromptConfig.java            # System guardrail prompt loader
│   │   │   └── RestClientConfig.java        # HTTP client bean
│   │   ├── controller/
│   │   │   ├── ChatController.java          # POST /api/v1/chat/query
│   │   │   └── DocumentController.java      # POST /api/v1/documents/upload
│   │   ├── dto/
│   │   │   ├── ChatRequest.java             # { query, topK }
│   │   │   ├── ChatResponse.java            # { answer, sourceDocuments, aiProvider }
│   │   │   ├── DocumentChunk.java           # Internal chunk representation
│   │   │   └── DocumentUploadResponse.java  # Upload result
│   │   ├── provider/
│   │   │   ├── AiProvider.java              # Interface
│   │   │   ├── GeminiAiProvider.java        # Gemini implementation
│   │   │   ├── OpenAiAiProvider.java        # OpenAI implementation
│   │   │   └── OllamaAiProvider.java        # Ollama implementation
│   │   └── service/
│   │       ├── DocumentIngestionService.java  # Parse, chunk, embed, index
│   │       ├── EmbeddingService.java          # Embedding interface
│   │       ├── GeminiEmbeddingService.java    # Gemini embedding client
│   │       ├── RagChatService.java            # RAG pipeline orchestrator
│   │       └── VectorSearchService.java       # ES vector CRUD + search
│   └── resources/
│       ├── application.yml                    # All configuration
│       └── prompts/
│           └── system-guardrail.md            # System prompt with guardrails
└── test/
    └── java/com/chatbot/
        └── DocumentIngestionServiceTest.java  # Chunking logic test
```

## Switching AI Providers

Set the `AI_PROVIDER` environment variable:

| Value | Provider | Requires |
|---|---|---|
| `gemini` | Google Gemini | `GEMINI_API_KEY` |
| `openai` | OpenAI | `OPENAI_API_KEY` |
| `ollama` | Local Ollama | Running Ollama on `OLLAMA_BASE_URL` |

Example:
```powershell
$env:AI_PROVIDER="openai"
$env:OPENAI_API_KEY="sk-..."
```

## System Guardrails

The system prompt in [`system-guardrail.md`](src/main/resources/prompts/system-guardrail.md) enforces:

- Answer **only** from the provided context documents
- Politely refuse if the answer isn't in the knowledge base
- Reject off-topic questions
- Resist prompt injection attempts

## Development

### Build & Test

```bash
mvn clean compile
mvn test
```

### Elasticsearch Index

The index `chatbot-knowledge-base` is auto-created on startup with:

| Field | Type | Details |
|---|---|---|
| `fileName` | `keyword` | Source document name |
| `fileType` | `keyword` | `pdf`, `docx`, `txt`, `md` |
| `chunkIndex` | `integer` | Position in document |
| `content` | `text` | Chunk text |
| `vector` | `dense_vector` | 768-dim, cosine similarity |

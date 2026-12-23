<div align="center">

# RepoLens — AI Codebase Assistant

**Connect your GitHub, index any repository, and chat with your code.**
Answers are grounded in your actual files and come with clickable citations — and everything runs on **local, free AI models** (Ollama). No paid API keys.

[![CI](https://github.com/parasparte12/Java_Project/actions/workflows/ci.yml/badge.svg)](https://github.com/parasparte12/Java_Project/actions/workflows/ci.yml)
![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.1-6DB33F?logo=springboot&logoColor=white)
![Spring AI](https://img.shields.io/badge/Spring_AI-2.0-6DB33F?logo=spring&logoColor=white)
![React](https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=black)
![Vite](https://img.shields.io/badge/Vite-646CFF?logo=vite&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16_+_pgvector-4169E1?logo=postgresql&logoColor=white)
![Ollama](https://img.shields.io/badge/Ollama-local_LLM-000000?logo=ollama&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-compose-2496ED?logo=docker&logoColor=white)

</div>

---

## Table of Contents

- [What is RepoLens?](#what-is-repolens)
- [Screenshots](#screenshots)
- [Features](#features)
- [How it works (in simple words)](#how-it-works-in-simple-words)
- [Design decisions](#design-decisions)
- [Evaluation results](#evaluation-results)
- [Quick start](#quick-start)
- [Getting started](#getting-started)
- [Configuration](#configuration)
- [API overview](#api-overview)
- [Tech stack](#tech-stack)
- [Project structure](#project-structure)
- [Performance tips](#performance-tips)
- [Troubleshooting](#troubleshooting)
- [Roadmap](#roadmap)
- [Future work](#future-work)

---

## What is RepoLens?

Ever opened a big repository and wondered *"where is login handled?"* or *"how does this flow work?"*

**RepoLens** lets you ask those questions in plain English. You sign in with GitHub, pick a repository, and RepoLens reads it for you. Then you chat with it, and every answer points back to the exact files it used.

> Think of it as **ChatGPT that has read your code** — but running on your own machine.

---

## Screenshots

<div align="center">

<img src="docs/screenshots/01-landing.png" alt="RepoLens landing page" width="850" />

*Landing page: sign in with GitHub to get started.*

<img src="docs/screenshots/02-workspace.png" alt="RepoLens workspace with indexed repositories" width="850" />

*Workspace: indexed repositories with their chunk count, and an "Update available" notice when GitHub has new commits.*

<img src="docs/screenshots/03-chat-citations.png" alt="RepoLens chat answer with citation chips" width="850" />

*Chat: a streamed answer with citation chips that open the cited lines on GitHub.*

</div>

---

## Features

| Feature | Description |
|---|---|
| **GitHub login** | Secure OAuth2 sign-in. Your GitHub token is stored **encrypted**. |
| **Repository sync** | Lists all your repos (public and private) straight from GitHub. |
| **One-click indexing** | Reads the repo, skips junk (`node_modules`, lock files, binaries), and splits code into searchable pieces. |
| **Live progress** | Watch indexing progress in real time (files processed, chunks created). |
| **Chat with your code** | Ask questions and get answers that stream in word by word. |
| **Line-level citations** | Every answer shows the source file and line range (for example `services/UserService.java:12-48`) as chips that open on GitHub at those lines. Only the relevant chunks get a chip (at most 4): the file named in the question, otherwise the files the answer mentions, otherwise the best-ranked chunks. |
| **Re-index** | Rebuild the whole index of a ready repository with one click. |
| **Incremental update** | The repository card and the chat page show "Update available" when GitHub has new commits. **Update index** embeds only new and changed files and removes deleted ones, instead of rebuilding everything. |
| **Safe re-index** | The old index stays in use until the new one is complete. If a re-index fails, the previous index keeps working and the card shows "Last re-index failed". You can keep chatting while a re-index runs. |
| **Repository overview** | An **Overview** page per repository: languages, modules, build and config files, top-level folders and entry points, collected by plain code, plus a short summary and a small flowchart written by the local model from those facts. Generated on demand, and marked "out of date" when the index moves to a newer commit. |
| **Retrieval evaluation** | Store test questions per repository with the files they should find, run them through retrieval and compare runs (hit@k, MRR, average chunks, keyword recall). A button adds 8 default questions. |
| **Restart recovery** | If the backend stops during indexing, the repository is marked as interrupted on the next start so it can be retried. |
| **Hybrid search** | Combines meaning-based vector search with exact keyword search, merges both with Reciprocal Rank Fusion and re-ranks by file path. Exact class and file names rank first, and overview questions find the README. |
| **Honest answers** | When no code is relevant enough, the assistant says so instead of guessing, and shows no citations. |
| **Conversation memory** | The last few messages are sent with each question, and short follow-ups such as "where is it stored?" are searched together with the previous question. |
| **Chat sessions** | Multiple conversations per repo, saved in the database. Creating a chat reuses the newest chat if nothing was asked in it yet, so no empty duplicates pile up. |
| **Stop** | Stops the answer immediately: the request to the model is cancelled, and the text written so far is saved and shown with a "Stopped" label. The same happens when the browser tab is closed mid-answer. |
| **Code blocks** | Rendered Markdown with copy and download buttons. |
| **Light / dark theme** | Switch from the header. |
| **100% local AI** | Uses [Ollama](https://ollama.com) — free, private, no API key. |

---

## How it works (in simple words)

RepoLens uses a technique called **RAG — Retrieval-Augmented Generation**. In plain English: *"before the AI answers, we first look up the relevant pieces of your code and show them to it."*

```mermaid
flowchart TD
    subgraph Indexing
        GH["GitHub repository"] --> FC["Filter and chunk with line numbers"]
        FC --> EM["Embeddings (Ollama mxbai-embed-large)"]
        EM --> DB[("Postgres + pgvector")]
    end
    subgraph Chat
        Q["Question"] --> HR["Hybrid retrieval: vector + exact-identifier keyword + re-rank"]
        HR --> PR["Prompt with chat history"]
        PR --> LM["Local model qwen2.5:7b"]
        LM --> AN["Streamed answer with citation chips"]
    end
    DB --> HR
```

Indexing runs in the background when you click **Index** or **Update index**. RepoLens reads the file tree from GitHub, skips files that are not worth searching, and cuts every file into chunks along line boundaries, so each chunk knows its line range. Each chunk is turned into an embedding of 1024 numbers by `mxbai-embed-large` and stored in Postgres with pgvector. A question is searched by meaning and, when it names an exact class, file or setting, also by keyword, and the results are re-ranked. The best chunks, the last few chat messages and the question go to `qwen2.5:7b`, and the answer streams back with chips that link to the cited lines on GitHub.

The steps below explain each part in more detail.

### Step 1 — Indexing (done once per repo)

```mermaid
flowchart LR
    A["Click Index"] --> B["POST /api/repos/id/index"]
    B --> C["Validate and set status INDEXING"]
    C --> D["Background job"]
    D --> E["Fetch file tree from GitHub"]
    E --> F["Filter out junk files"]
    F --> G["Split files into chunks"]
    G --> H["Turn chunks into vectors - Ollama embeddings"]
    H --> I[("Store in PostgreSQL + pgvector")]
    I --> J["Status READY"]
```

1. You click **Index**. The server replies immediately and keeps working in the background.
2. It reads the file list of the latest commit from GitHub and downloads the files, skipping `node_modules`, lock files, huge or binary files. Files with null bytes near the start are treated as binary and skipped; UTF-16 text (for example files written by PowerShell's `>`) is decoded properly, and any remaining null characters are removed, because PostgreSQL text cannot store them.
3. Each file is cut into small **chunks** along line boundaries. Every chunk remembers its line range and starts with a header such as `// File: src/App.java (lines 10-40)`, so answers can cite exact lines.
4. Each chunk is converted into a list of numbers (an **embedding**) that captures its *meaning*.
5. Those numbers are stored in **pgvector**, a vector search extension for PostgreSQL.
6. The dashboard polls the status and unlocks chat when it's **READY**.

**Safe re-indexing.** Every indexing run gets its own id, and every chunk stores the id of the run that created it. Search only uses the chunks of the repository's active run. A new run becomes active only after it finished successfully, and only then are the old chunks deleted. If a run fails, its own chunks are removed and the previous index is left untouched. Indexing runs on a small background pool of two threads, and a double click on Index cannot start two runs.

### Keeping the index up to date

Every index remembers the commit it was built from and, for each file, the Git **blob SHA** (a fingerprint of the file content). This is stored in the `last_indexed_commit_sha` column and the `indexed_files` table.

- **Checking for changes** (`GET /api/repos/{id}/freshness`): one small GitHub call returns the latest commit SHA of the default branch. Only when it differs does a second call read the file tree, which already contains every blob SHA, so the number of changed files is known without downloading any file. Answers are cached for `app.indexing.freshness-cache-seconds` (2 minutes), and the frontend asks at most every 2 minutes, only for ready repositories.
- **Update index** (`POST /api/repos/{id}/sync`) compares the tree with `indexed_files`:
  - unchanged files are skipped;
  - new and changed files are downloaded and embedded;
  - removed files (or files the filter now skips) lose their chunks.
- **Same safety rules as a full run.** The new chunks are stored first under the update's own run id, which search ignores. When all files are done, one database transaction deletes the old chunks of the changed and removed files, moves the new chunks into the live run, and updates `indexed_files` and the commit SHA. If the update fails or the backend restarts, only the update's own chunks are removed and the previous index keeps working.
- If there is no new commit, the update finishes at once without reading the tree.
- A repository indexed before change tracking has no file list yet, so its first update is a full re-index that fills it in. **Re-index** always rebuilds everything and also refreshes the file list.
- A file that cannot be downloaded is skipped and picked up by the next update after a new commit.

**One bad file cannot break a run.** Chunks are stored in batches. If a batch is rejected, its chunks are stored one by one, and only the file whose chunk still fails is skipped (a file is always indexed completely or not at all). The run still fails, and the previous index stays in use, when the store itself is not working: Ollama or PostgreSQL cannot be reached, the embedding model is missing, or chunks of several different files all fail. Every skipped file is logged with its reason, and the repository card shows "N files skipped in the last run" with the paths and reasons.

### Step 2 — Chatting

```mermaid
sequenceDiagram
    actor U as User
    participant FE as React app
    participant BE as Spring Boot
    participant DB as pgvector
    participant AI as Ollama

    U->>FE: "How does GitHub login work?"
    FE->>BE: POST /api/chat/sessions/id/messages
    BE->>BE: Check session and that repo is READY
    BE->>BE: Save the question
    BE->>DB: Hybrid search - vector and keyword search
    DB-->>BE: Chunks plus file paths
    BE->>BE: Fuse, re-rank, keep the best 8
    BE->>AI: System rules + recent messages + code context + question
    AI-->>BE: Answer, token by token
    BE-->>FE: Server-Sent Events stream
    FE-->>U: Answer types out live with citations
    BE->>BE: Save the full answer and citations
```

The server streams the answer using **SSE (Server-Sent Events)**, a one-way live connection. The events are:

| Event | What it carries |
|---|---|
| `user_message` | Your saved question |
| `token` | One piece of the answer (sent many times) |
| `assistant_message` | The full answer plus citations |
| `done` | The stream is finished |

### How hybrid search works

Vector search finds code with a similar *meaning*, but it can miss exact names: a question about `CryptoConfig` should find `CryptoConfig.java` first. Keyword search is the opposite. RepoLens uses both:

1. **Read the question.** Exact identifiers (`startIndexing`, `GithubApiClient`, `TOP_K_CHUNKS`, `app.rag.top-k`), file names (`pom.xml`) and meaningful words are extracted, and overview questions ("What is the purpose of this project?") are recognised.
2. **Vector search** returns up to `app.rag.candidate-k` chunks whose similarity is at least `app.rag.similarity-threshold`. The question is prefixed with the short search instruction that the `mxbai-embed-large` model expects.
3. **Keyword search** runs only when the question contains an exact name (an identifier or a file name). It uses PostgreSQL full-text search (`simple` configuration, so code words are not changed) over the chunk text, backed by a GIN index that is created automatically at startup. Plain words such as "routes" or "test" are left to vector search, because they appear in too many files.
4. **Overview questions** also get the first chunks of the root README.
5. **Reciprocal Rank Fusion** merges the lists. Only keyword results that really contain an exact name from the question take part, so a common word cannot lift an unrelated file. With `app.rag.rrf-k=10` the vector order still matters: rank 1 is clearly ahead of rank 5.
6. **Local re-rank** (no extra model call):
   - a strong boost when the file is named in the question (`CryptoConfig` finds `CryptoConfig.java`);
   - a small boost when a question word matches a word of the file *name* (`IndexingService` for "indexing"). Folder names and generic words such as `api`, `app`, `main`, `src`, `service` or `test` do not count, and simple plural or `-ing` forms are matched;
   - a small boost when the path fits the topic, for example `entity/` for "data model" or `controller` for "routes";
   - README files for overview questions.

   Name-word and topic boosts together are capped, so a path match can move a file up a few places but cannot beat a much better vector result. Lock, minified and generated files are penalised.
7. The best `app.rag.top-k` chunks are sent to the model. If nothing is left, the model is told that no relevant code was found.
8. **Citation chips** are chosen when the answer is saved, so the live answer and a reload show the same chips. Similarity scores are too close together to separate relevant from merely related chunks (on-topic candidates usually lie within 0.02 to 0.15 of the best one), so the chips follow what the question and the answer name:
   - the question names a retrieved file (for example "What does notes-test.md say?"): only that file;
   - otherwise the retrieved files the answer mentions, by full path, short path or file name (case does not matter, and files that were not retrieved are ignored);
   - otherwise the best-ranked chunks.

   At most `app.rag.max-citations` chips are shown. This limits only the chips: the model still gets all `app.rag.top-k` chunks, and the evaluation page (Hit@k) measures those chunks, so retrieval quality is not affected. Answers saved before this change keep the chips they were saved with.

Set `app.rag.hybrid-enabled=false` to go back to plain vector search of the top 8 chunks. To compare both without a restart, use the retrieval mode choice on the evaluation page.

### Repository overview

The **Overview** link on a repository card opens a page that explains the repository to someone new. Click **Generate overview** once the repository is indexed. The overview is not generated during indexing, because a 7B model on a CPU can need a minute or two.

1. **Facts, collected by plain code** from one GitHub tree call at the indexed commit (no file contents, no model):
   - languages, counted by file extension;
   - modules: folders with their own build file (`pom.xml`, `package.json`, `build.gradle`, `go.mod`, `pyproject.toml` and similar);
   - build, container and config files (Docker Compose, Dockerfile, Vite, Spring Boot config, GitHub Actions and similar);
   - top-level folders with their file count, and files in the root;
   - entry points found by name (`*Application.java`, `main.py`, `src/main.jsx` and similar), outside test folders.

   Dependency and build output folders (`node_modules`, `target`, `dist` and similar) are left out.
2. **Summary and diagram, written by the local model.** The prompt is short: the facts above and the start of the README (at most 3000 characters). The model is told to use only those facts and to write 3 to 5 sentences and a Mermaid flowchart with at most 10 nodes. It uses the same chat model as chat (`spring.ai.ollama.chat.model`); the overview has no settings of its own.
3. **The diagram is validated before it is stored:**
   - only `flowchart` or `graph` is allowed, at most 40 lines and 2000 characters;
   - directives, `click`, styles, links and HTML are rejected, and so are characters such as `<`, `&` and `#`;
   - there must be at least one connection.

   If the diagram is rejected, the page shows the plain list of modules and the reason instead. Nothing from the model's answer is executed. The browser renders the diagram with Mermaid's `strict` security level, and the mermaid package is loaded only on this page.
4. **Stored with the commit it describes** in the `repo_overviews` table. When the index moves to a newer commit, the page says "Overview is out of date".
5. **Same job safety as indexing:**
   - it runs on the same two-thread background pool;
   - a double click cannot start two jobs (one atomic update claims the job);
   - a failed run keeps the previous overview and shows the error;
   - a run interrupted by a restart is ended on the next start.

### Measuring retrieval quality

The answer can only be as good as the code chunks that retrieval finds. The **Evaluate** link on a repository card opens a page to measure this without calling the chat model:

1. Add test questions, each with the file paths a good answer should be based on (for example `src/auth/LoginService.java`, or a folder such as `src/auth/`). **Add default questions** creates up to 8 common questions (purpose, entry point, build tool, authentication, configuration, tests, data model, API routes) with files picked from the index.
2. Choose the retrieval mode, **Hybrid search (vector + keyword + re-rank)** or **Vector only (baseline, top 8)**, and click **Run evaluation** with a label such as `baseline`. Every question goes through the same retrieval that chat uses. Both modes run on the same questions, so the two runs can be compared side by side.
3. Compare runs in the table:
   - **Hit@k**: share of questions where an expected file is among the top k chunks.
   - **MRR** (mean reciprocal rank): 1.000 when the first chunk is always from an expected file, 0.500 when it is usually the second.
   - **Avg chunks**: how many chunks were returned per question.
   - **Keyword recall**: share of the optional keywords found in the retrieved text.
4. Click a run to see each question: the rank of the first correct file and the top files with the vector similarity of their best chunk.

The results for this repository are in [Evaluation results](#evaluation-results).

---

## Design decisions

1. **Line-based chunks.** Files are cut at line boundaries (at most 800 characters per chunk, with 100 characters of overlap), and every chunk stores its line range. That is what lets a citation chip open the exact lines on GitHub. The price is that a long method can be split over two chunks.
2. **Hybrid retrieval.** Vector search alone ranks files by similar meaning, so a question about `CryptoConfig` can rank a related config file above `CryptoConfig.java` itself. Exact names are therefore also searched with PostgreSQL full-text search, both lists are merged with Reciprocal Rank Fusion, and a small re-rank boosts files that the question names.
3. **Safe re-index with a run id.** Every indexing run tags its chunks with its own id, and the repository switches to the new run only after it has finished. A failed run removes only its own chunks, so the old index stays and keeps answering questions.
4. **Incremental sync by file blob SHA.** The GitHub file tree already holds a fingerprint (blob SHA) for every file. Comparing it with the stored one shows which files are new, changed or removed, so only those are downloaded and embedded. Embedding is the slowest step, so this saves most of the time.
5. **Local model.** Ollama keeps the code on your own machine and costs nothing, but a 7B model is less accurate than large hosted models: an answer can miss details, and the overview diagram can be incomplete. A larger local model can be set with `OLLAMA_CHAT_MODEL`, and a hosted model could be configured later through Spring AI.
6. **Repository overview: facts by code, words by the model.** Languages, modules, build files, top-level folders and entry points are collected by plain code from the file tree, so they are always correct. The model only writes the short summary and the diagram from those facts, and the diagram is validated before it is shown.

---

## Evaluation results

Measured on this repository (Java_Project) with 16 questions: 8 overview-style questions and 8 that name an exact class, file or setting. Only retrieval is measured, not the written answer.

- **Hit@8**: the expected file is among the top 8 chunks.
- **MRR** (mean reciprocal rank): the average of 1 / rank of the first correct file.

| Retrieval mode | Hit@8 | MRR |
|---|---|---|
| Vector only | 14 / 16 (87.5%) | 0.55 |
| Hybrid | 15 / 16 (93.8%) | 0.68 |

| Question type | Vector Hit@8 | Vector MRR | Hybrid Hit@8 | Hybrid MRR |
|---|---|---|---|---|
| Overview-style (8) | 7 / 8 | 0.49 | 8 / 8 | 0.75 |
| Exact-name (8) | 7 / 8 | 0.61 | 7 / 8 | 0.62 |

**Notes**

- Hybrid search helps most on broad questions: the correct file moves up, which shows in the higher MRR.
- One question, "Which files are skipped when a repository is indexed?", misses in both modes, because the question and the file use different words.
- This is a small set on one repository (two runs of 8 questions, combined). It shows a trend; it is not a benchmark.

**How to reproduce:** open the **Evaluate** page of an indexed repository, click **Add default questions** (or add your own), then run the evaluation once with **Vector only (baseline, top 8)** and once with **Hybrid search (vector + keyword + re-rank)**, and compare the two runs.

---

## Quick start

For Windows PowerShell, with Java 21, Node.js, Docker Desktop and Ollama installed. The full walkthrough is in [Getting started](#getting-started).

```powershell
# 1. Clone the project
git clone https://github.com/parasparte12/Java_Project.git; cd Java_Project

# 2. Create your .env, then fill in the values (see "3. Add your secrets" below)
Copy-Item .env.example .env

# 3. Start PostgreSQL 16 with pgvector on port 5433
docker compose up -d postgres

# 4. Download the chat model and the embedding model
ollama pull qwen2.5:7b; ollama pull mxbai-embed-large

# 5. Run the backend (port 8080) and, in a second terminal, the frontend (port 5173)
cd backend/java-project; .\mvnw.cmd spring-boot:run
cd frontend; npm install; npm run dev
```

The backend needs the variables from `.env` in its environment. Load them first as shown in [3. Add your secrets](#3-add-your-secrets). Then open **http://localhost:5173** and sign in with GitHub.

---

## Getting started

### Prerequisites

| Tool | Version | Check with |
|---|---|---|
| Java JDK | 21 | `java -version` |
| Node.js | 20+ | `node -v` |
| Docker Desktop | any recent | `docker -v` |
| [Ollama](https://ollama.com/download) | latest | `ollama -v` |
| A GitHub account | — | — |

### 1. Clone the project

```bash
git clone https://github.com/parasparte12/Java_Project.git
cd Java_Project
```

### 2. Create a GitHub OAuth app

1. Go to **GitHub → Settings → Developer settings → OAuth Apps → New OAuth App**.
2. Fill in:
   - **Homepage URL:** `http://localhost:5173`
   - **Authorization callback URL:** `http://localhost:8080/login/oauth2/code/github`
3. Copy the **Client ID** and generate a **Client Secret**.

> **Warning:** Never commit your client secret. Keep it in a `.env` file or environment variables.

### 3. Add your secrets

All secrets live in a `.env` file in the project root. It is git-ignored; only the placeholder file `.env.example` is committed.

```powershell
Copy-Item .env.example .env
```

Open `.env` and fill in:

| Variable | Value |
|---|---|
| `POSTGRES_PASSWORD` | Any strong password. Docker uses it to create the database, the backend uses it to connect. |
| `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET` | From the OAuth app of step 2. |
| `TOKEN_ENCRYPTOR_PASSWORD` | A long random string. Encrypts the GitHub tokens stored in the database. |
| `TOKEN_ENCRYPTOR_SALT` | Exactly 16 hex characters. |
| `OLLAMA_CHAT_MODEL` | Optional, default `qwen2.5:7b`. |
| `COOKIE_SECURE` | Optional, default `false`. Set `true` only when the app is served over HTTPS. |

Generate the encryptor password and salt in PowerShell:

```powershell
# Password: 32 random bytes as Base64
[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))

# Salt: 8 random bytes as 16 hex characters
-join ([Security.Cryptography.RandomNumberGenerator]::GetBytes(8) | ForEach-Object { $_.ToString("x2") })
```

> **Warning:** Keep the encryptor password and salt once chosen. If they change, stored GitHub tokens can no longer be decrypted and users must sign in again.

Docker Compose reads `.env` automatically. Spring Boot does not, so the backend needs the variables passed in. In VS Code, add an `envFile` to `.vscode/launch.json` (the `.vscode` folder is git-ignored):

```json
{
  "version": "0.2.0",
  "configurations": [
    {
      "type": "java",
      "name": "RepoLens backend",
      "request": "launch",
      "mainClass": "com.parasparte12.javaproject.JavaProjectApplication",
      "projectName": "java-project",
      "envFile": "${workspaceFolder}/.env"
    }
  ]
}
```

To run from a PowerShell terminal instead, load `.env` into the current session first (from the project root):

```powershell
Get-Content .env | Where-Object { $_ -match '^[A-Z_]+=' } | ForEach-Object {
  $name, $value = $_ -split '=', 2
  Set-Item "env:$name" $value
}
```

### 4. Start the database

```bash
docker compose up -d postgres
```

This starts PostgreSQL 16 with pgvector on **port 5433**.

> **Warning:** Never run `docker compose down -v` — it deletes your database volume (indexed repos and chats).

### 5. Download the AI models

```bash
ollama pull qwen2.5:7b
ollama pull mxbai-embed-large
```

Make sure Ollama is running (`ollama list` should work).

### 6. Run the backend

```bash
cd backend/java-project
./mvnw spring-boot:run        # Windows PowerShell: .\mvnw.cmd spring-boot:run
```

The API starts on **http://localhost:8080**. On first start, Hibernate creates the tables and Spring AI creates the `vector_store` table (1024 dimensions).

### 7. Run the frontend

```bash
cd frontend
npm install
npm run dev
```

Open **http://localhost:5173**, sign in with GitHub, click **Index** on a repository, and start chatting.

### 8. Run the tests

```bash
cd backend/java-project
./mvnw test
```

The unit tests need no database and no Ollama. The full application test (`contextLoads`) starts the whole app, so it only runs when Postgres and Ollama are up, the variables from `.env` are set, and `REPOLENS_IT=true` is set as well.

---

## Configuration

Main settings live in `backend/java-project/src/main/resources/application.properties`.

| Setting | Purpose | Default |
|---|---|---|
| `spring.datasource.*` | PostgreSQL connection (`localhost:5433`) | — |
| `spring.ai.ollama.base-url` | Where Ollama runs | `http://localhost:11434` |
| `spring.ai.ollama.chat.model` | Chat model | `qwen2.5:7b` |
| `spring.ai.ollama.embedding.model` | Embedding model | `mxbai-embed-large` |
| `spring.ai.vectorstore.pgvector.dimensions` | Vector size — **must match the embedding model** | `1024` |
| `app.frontend-url` | Where to redirect after login | `http://localhost:5173` |
| `app.indexing.max-file-bytes` | Skip files larger than this | `102400` |
| `app.indexing.chunk-size` | Maximum characters per chunk | `800` |
| `app.indexing.chunk-overlap` | Characters repeated between neighbouring chunks (capped at half the chunk size) | `100` |
| `app.indexing.freshness-cache-seconds` | How long a freshness answer from GitHub is reused per repository | `120` |
| `app.github.api-delay-ms` | Small pause between GitHub requests | `50` |
| `app.rag.hybrid-enabled` | Hybrid search; `false` means plain vector search as before | `true` |
| `app.rag.top-k` | Maximum chunks sent to the model per question | `8` |
| `app.rag.candidate-k` | Candidates each search returns before fusion | `24` |
| `app.rag.similarity-threshold` | Minimum vector similarity (0 to 1) for a chunk to count as relevant. It separates unrelated questions (best score about 0.4) from on-topic ones (about 0.6 to 0.8); it does not rank chunks within a topic | `0.55` |
| `app.rag.rrf-k` | Reciprocal Rank Fusion constant; higher values flatten rank differences | `10` |
| `app.rag.history-messages` | Earlier chat messages sent with each question | `6` |
| `app.rag.history-max-chars` | Maximum total characters of those messages | `4000` |
| `app.rag.query-prefix` | Search instruction put before the question for the embedding model (hybrid only) | `Represent this sentence for searching relevant passages:` |
| `app.rag.max-citations` | Most citation chips shown under an answer (the model still gets all `top-k` chunks) | `4` |
| `app.rag.citations-from-answer` | Show chips for the retrieved files the answer mentions; `false` shows the best-ranked chunks instead | `true` |

> **Note:** If you change the embedding model, the vector dimension changes too, and you must **re-index** your repositories.

---

## API overview

All endpoints need a logged-in session (cookie), except login.

**Auth**
| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/auth/login-url` | GitHub login URL |
| GET | `/api/auth/me` | Current user (401 when the signed-in user no longer exists, so the app returns to the login page) |
| POST | `/api/auth/logout` | Log out |

**Repositories**
| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/repos?refresh=true` | List repos (sync from GitHub) |
| GET | `/api/repos/{id}` | One repo |
| POST | `/api/repos/{id}/index` | Start a full re-index (returns immediately) |
| POST | `/api/repos/{id}/sync` | Start an incremental update: only new, changed and removed files (returns immediately) |
| GET | `/api/repos/{id}/freshness` | Whether the index is behind GitHub: `UP_TO_DATE`, `BEHIND` (with `changedFiles`), `UNTRACKED`, `NOT_INDEXED`, `INDEXING` or `UNKNOWN` |
| GET | `/api/repos/{id}/status` | Indexing progress |

**Chat**
| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/chat/sessions` | Create a chat for a repo (returns the newest chat instead if it has no messages yet) |
| GET | `/api/chat/sessions?repositoryId=` | List chats of a repo |
| GET | `/api/chat/sessions/{id}` | Message history |
| POST | `/api/chat/sessions/{id}/messages` | Ask a question (SSE stream) |
| POST | `/api/chat/sessions/{id}/stop` | Stop the running answer: 200 with the saved partial answer (`stopped: true`), or 204 when there was nothing to save |

**Evaluation**
| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/repos/{id}/eval/questions` | List test questions |
| POST | `/api/repos/{id}/eval/questions` | Add a question (`question`, `expectedPaths`, `keywords`) |
| DELETE | `/api/repos/{id}/eval/questions/{questionId}` | Delete a question |
| POST | `/api/repos/{id}/eval/questions/seed` | Add the 8 default questions |
| GET | `/api/repos/{id}/eval/runs` | Last 10 runs with per-question results |
| POST | `/api/repos/{id}/eval/runs` | Run all questions through retrieval (`label` and `hybrid` are optional; `hybrid` `true` or `false` overrides `app.rag.hybrid-enabled` for this run only) |

**Overview**

| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/repos/{id}/overview` | The stored overview: `status` (`NONE`, `RUNNING` or `READY`), facts, summary, validated diagram, commit and `outOfDate` |
| POST | `/api/repos/{id}/overview` | Start generating the overview in the background (returns immediately; one job per repository at a time) |

---

## Tech stack

**Backend** (`backend/java-project`)
- Java 21, Spring Boot 4.1, Maven
- Spring Security with GitHub OAuth2 (session cookie)
- Spring Data JPA, PostgreSQL 16
- **Spring AI 2.0** — chat client, embeddings, pgvector vector store
- Ollama: `qwen2.5:7b` (chat) and `mxbai-embed-large` (embeddings, 1024 dimensions)
- Lombok, Jakarta Validation

**Frontend** (`frontend`)
- React 19 + Vite (plain JavaScript / JSX)
- React Router, TanStack Query
- `react-markdown` + `remark-gfm`, `lucide-react`, `sonner` (toasts), `next-themes`

**Infrastructure**
- Docker Compose for PostgreSQL with pgvector

---

## Project structure

```text
Java_Project/
├── .github/workflows/ci.yml      # CI: backend tests, frontend lint and build
├── docker-compose.yml            # PostgreSQL + pgvector
├── docs/screenshots/             # Images used in this README
├── backend/java-project/
│   ├── pom.xml
│   └── src/main/java/com/parasparte12/javaproject/
│       ├── config/               # Security, CORS, crypto, async executor
│       ├── controllers/          # Auth, Repo, Chat REST endpoints
│       ├── dto/                  # Request / response records
│       ├── entity/               # User, Repository, IndexedFile, RepoOverview, ChatSession, ChatMessage, EvalQuestion, EvalRun
│       ├── exceptions/           # Global error handling
│       ├── repository/           # Spring Data JPA repositories
│       ├── security/             # OAuth2 user service, current user
│       └── services/
│           ├── github/           # GitHub API client and rate limiter
│           ├── indexing/         # File filter, chunker, indexing and incremental sync, freshness check
│           ├── ai/               # Retriever, prompt builder, conversation memory, SSE streaming
│           │   └── retrieval/    # Hybrid search: query terms, keyword search, rank fusion, re-rank
│           ├── evaluation/       # Retrieval metrics, default questions, evaluation service
│           ├── overview/         # Repository facts, overview prompt, Mermaid validation, overview job
│           ├── ChatService.java
│           ├── RepoService.java
│           └── UserService.java
└── frontend/src/
    ├── components/               # AppShell, dashboard, chat, evaluation and overview UI
    ├── hooks/                    # useAuth, useRepos, useChat, useEvaluation, useOverview
    ├── lib/                      # API client, SSE stream reader, helpers
    ├── pages/                    # Landing, Login, Dashboard, Chat
    └── provider/                 # Query, Theme, RequireAuth
```

---

## Performance tips

Local models run on your own hardware, so speed depends on your machine.

- **Slow first answer?** The model is loading into memory. Keep it loaded: `setx OLLAMA_KEEP_ALIVE "60m"` (Windows), then restart Ollama.
- **No GPU?** Use a smaller chat model, for example `qwen2.5-coder:3b`, and change `spring.ai.ollama.chat.model`.
- **Want faster prompts?** Lower `app.rag.top-k` (fewer chunks sent to the model) or `app.rag.history-messages`.
- **Tuning the similarity threshold?** Set `logging.level.com.parasparte12.javaproject.services.ai.retrieval=DEBUG` to log the similarity of every vector result, or open a run on the evaluation page, which shows the similarity next to each top file. Pick a value just below the lowest similarity of the correct first files, then run the evaluation again and check that Hit@k did not drop.
- Check whether Ollama uses your GPU with `ollama ps`.

---

## Troubleshooting

| Problem | Fix |
|---|---|
| `password authentication failed` (28P01) | The backend isn't receiving `POSTGRES_PASSWORD`. Set it in your environment or `.vscode/launch.json` `envFile`. |
| `Connection to localhost:5433 refused` | Start the DB: `docker compose up -d postgres`. |
| `expected 1536 dimensions, not 1024` | The vector table was created with the wrong size. Make sure `pgvector.dimensions=1024`. |
| Red toast `... is not valid JSON` while chatting | Make sure the backend sends each token as JSON (`ChatStreamHandler.appendToken`). |
| Chat stays on "thinking" for a long time | See [Performance tips](#performance-tips). |
| Card shows "N files skipped in the last run" | Open the list to see each file and the reason, for example "looks binary" or the PostgreSQL error. The rest of the repository is indexed normally. |
| Card says "Indexing was interrupted by a restart" | The backend stopped while indexing. Click **Retry** or **Re-index** to run it again. |
| Blank frontend page | Open the browser console; check imports and that files containing JSX end in `.jsx`. |

---

## Roadmap

- [x] Line numbers in citations (jump to the exact lines)
- [x] Save partial answers when you press **Stop**
- [x] Re-index only changed files (incremental indexing)
- [ ] Rename and delete chat sessions
- [ ] Syntax highlighting in code blocks
- [ ] Deployment guide (Docker for the whole stack)
- [x] Automated tests in CI (GitHub Actions runs the backend tests and the frontend lint and build)

---

## Future work

- **Deployment to AWS.** Run the backend and Postgres with pgvector in containers (for example ECS, or EC2 with Docker Compose), and serve the built frontend from S3 behind CloudFront. Ollama needs a GPU instance for usable speed, so this is mostly a question of cost.
- **Re-index on push.** A GitHub webhook could start the existing incremental re-index when new commits arrive, so the index and the repository overview never fall behind.
- **Smarter chunking.** Split Java and JavaScript files by class and function instead of by line count, so that each search hit holds one complete piece of code.

---

<div align="center">

Built with curiosity by **[Paras Parte](https://github.com/parasparte12)**

</div>

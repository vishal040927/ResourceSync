# ResourceSync â€” Startup Guide

## 1. Overview

ResourceSync consists of three application services:

- **Backend:** Spring Boot REST API.
- **Frontend:** React application powered by Vite.
- **ML Service:** FastAPI-based machine learning service.

PostgreSQL is required for backend database operations.

## 2. Prerequisites

Install the following software:

- Java JDK 21
- Node.js and npm
- Python 3.12
- PostgreSQL
- Git (for cloning the repository)

## 3. First-time setup

1. Clone or download the ResourceSync repository.
2. Install the required software.
3. Create the local environment files using the `.env.example` templates and the Environment Configuration Guide.
4. Create the PostgreSQL database.
5. Configure the database credentials and ML service authentication token.
6. Install frontend and Python dependencies.
7. Allow Flyway to apply the database migrations through the backend startup process.

### Frontend dependencies

```powershell
Set-Location .\frontend
npm install
```

### ML dependencies

```powershell
Set-Location ..\ml-service
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
```

## 4. Starting services individually

Open three separate PowerShell windows.

### Terminal 1 â€” Backend

```powershell
Set-Location D:\ResourceSync\startup
.\start-backend.example.ps1
```

Backend default development port: `8080`.

### Terminal 2 â€” ML Service

```powershell
Set-Location D:\ResourceSync\startup
.\start-ml-service.example.ps1
```

The example startup command uses port `8000`. Confirm that this matches the actual backend ML-service configuration before use.

### Terminal 3 â€” Frontend

```powershell
Set-Location D:\ResourceSync\startup
.\start-frontend.example.ps1
```

Vite selects its configured development port. Use the URL printed in the terminal.

## 5. Master startup script

After configuring and verifying all three individual scripts, the master script can launch them in separate PowerShell windows:

```powershell
Set-Location D:\ResourceSync\startup
.\start-resourcesync.example.ps1
```

Check each window for successful startup.

## 6. Stopping the application

Use `Ctrl+C` in each service's PowerShell window.

Do not terminate unrelated Java, Python or Node.js processes.

## 7. Troubleshooting

### Port already in use

Identify the process listening on the required port before stopping anything. Do not terminate an unknown process.

### Missing environment variables

Check the relevant local environment file and confirm that required values are configured.

### Database connection failure

Verify PostgreSQL is running, the database exists and credentials are correct.

### Frontend dependency failure

Run:

```powershell
npm install
```

from the frontend directory.

### ML dependency failure

Run:

```powershell
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
```

from the ML service directory.

## 8. Security

- Never upload `.env`, `.env.local`, passwords or service tokens.
- Use the `.env.example` files as templates only.
- Never share personal database backups or credentials.
- Use locally generated credentials on each installation.

## 9. Important research limitation

The frozen NHS research models were developed using a defined set of NHS providers. They are not validated for arbitrary unseen hospitals.

Demonstration analytics must not be interpreted as genuine hospital validation or clinical decision approval.

## 10. Verification

Run the backend, frontend and ML automated tests using the instructions in the Testing Guide.

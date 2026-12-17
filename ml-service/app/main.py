from datetime import datetime, timezone

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from app.routes import router


app = FastAPI(
    title="ResourceSync ML Service",
    description=(
        "Machine learning, hospital resource forecasting, "
        "model management and shortage risk assessment."
    ),
    version="1.1.0",
)

app.include_router(router)


@app.exception_handler(RequestValidationError)
async def validation_exception_handler(
    request: Request,
    exception: RequestValidationError,
):
    body = await request.body()

    print("\n========== FASTAPI VALIDATION ERROR ==========")
    print("Request URL:", request.url)
    print("Validation details:", exception.errors())
    print(
        "Received request body:",
        body.decode("utf-8", errors="replace"),
    )
    print("==============================================\n")

    return JSONResponse(
        status_code=422,
        content={
            "detail": exception.errors(),
            "message": "Request validation failed.",
        },
    )


@app.get("/")
def root():
    return {
        "application": "ResourceSync ML Service",
        "status": "running",
        "version": "1.1.0",
    }


@app.get("/health")
def health():
    return {
        "status": "UP",
        "service": "ResourceSync ML Service",
        "timestamp": datetime.now(timezone.utc),
    }
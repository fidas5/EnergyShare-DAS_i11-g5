
import os
from pathlib import Path

from dotenv import load_dotenv
import py_eureka_client.eureka_client as eureka_client

# Load the local .env file explicitly
BASE_DIR = Path(__file__).resolve().parent
load_dotenv(BASE_DIR / ".env")

from app import create_app

app = create_app()


def register_with_eureka(port):
    """Register the RAG Assistant with Eureka."""

    enabled = (
            os.getenv("EUREKA_CLIENT_ENABLED", "true").lower()
            == "true"
    )

    if not enabled:
        print("Eureka registration disabled")
        return

    eureka_server = os.getenv(
        "EUREKA_SERVER_URL",
        "http://localhost:8761/eureka/"
    )

    service_name = os.getenv(
        "SPRING_APPLICATION_NAME",
        "rag-assistant-service"
    )

    instance_host = os.getenv(
        "EUREKA_INSTANCE_HOSTNAME",
        "localhost"
    )

    instance_port = int(
        os.getenv("EUREKA_INSTANCE_PORT", str(port))
    )

    eureka_client.init(
        eureka_server=eureka_server,
        app_name=service_name,
        instance_port=instance_port,
        instance_host=instance_host,
    )

    print(
        f"RAG Assistant registered with Eureka: "
        f"{service_name} ({instance_host}:{instance_port})"
    )


if __name__ == "__main__":
    port = int(os.getenv("PORT", "5006"))

    host = os.getenv(
        "FLASK_HOST",
        "127.0.0.1"
    )

    debug = (
            os.getenv("FLASK_DEBUG", "false").lower()
            == "true"
    )

    # Avoid duplicate Eureka registration
    # when the Flask debug reloader starts.
    if not debug or os.environ.get("WERKZEUG_RUN_MAIN") == "true":
        register_with_eureka(port)

    app.run(
        host=host,
        port=port,
        debug=debug,
    )

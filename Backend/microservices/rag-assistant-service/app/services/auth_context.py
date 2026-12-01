
import os

from dotenv import load_dotenv

load_dotenv()


def current_owner_id():
    """
    Temporary local development identity.
    Replace with Keycloak JWT authentication later.
    """

    dev_auth_enabled = (
            os.getenv("DEV_AUTH_ENABLED", "false").lower()
            == "true"
    )

    if not dev_auth_enabled:
        raise RuntimeError(
            "Authentication is not configured"
        )

    return os.getenv(
        "DEV_USER_ID",
        "energyshare-dev-user"
    )

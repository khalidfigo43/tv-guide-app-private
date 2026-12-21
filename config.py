"""Runtime configuration.

Secrets are read from environment variables, never hard-coded.
Set TMDB_ACCESS_TOKEN in your shell, in a local .env file you export,
or as a GitHub Actions secret.
"""
import os

TMDB_ACCESS_TOKEN = os.getenv("TMDB_ACCESS_TOKEN", "")

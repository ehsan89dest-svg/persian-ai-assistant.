"""Optional server-side router for Bale AI. No credentials in this file."""
import os
import time
import requests

MODELS = {
    "fast": ("groq", "openai/gpt-oss-20b"),
    "quality": ("groq", "openai/gpt-oss-120b"),
    "qwen": ("groq", "qwen/qwen3-32b"),
    "glm": ("openrouter", os.getenv("OPENROUTER_GLM_MODEL", "")),
    "gemma": ("openrouter", os.getenv("OPENROUTER_GEMMA_MODEL", "")),
}
PROVIDERS = {
    "groq": ("https://api.groq.com/openai/v1/chat/completions", "GROQ_API_KEY"),
    "openrouter": ("https://openrouter.ai/api/v1/chat/completions", "OPENROUTER_API_KEY"),
}

def available():
    return [name for name, (provider, model) in MODELS.items()
            if model and os.getenv(PROVIDERS[provider][1])]

def reply(messages, mode="fast"):
    order = list(dict.fromkeys([mode, "fast", "quality", "qwen", "glm", "gemma"]))
    errors = []
    for name in order:
        if name not in available():
            continue
        provider, model = MODELS[name]
        url, key = PROVIDERS[provider]
        started = time.monotonic()
        try:
            response = requests.post(url, headers={
                "Authorization": "Bearer " + os.environ[key],
                "Content-Type": "application/json",
            }, json={"model": model, "messages": messages, "max_tokens": 512},
                timeout=(8, 25), allow_redirects=False)
            response.raise_for_status()
            answer = response.json()["choices"][0]["message"]["content"]
            if not isinstance(answer, str) or not answer.strip():
                raise ValueError("Empty response")
            return {"reply": answer, "model": name,
                    "elapsed_seconds": round(time.monotonic() - started, 3)}
        except (requests.RequestException, ValueError, KeyError, IndexError, TypeError) as exc:
            errors.append(name + ": " + type(exc).__name__)
    raise RuntimeError("No configured model succeeded: " + ", ".join(errors))

"""Server-side free-tier routing. Never embed credentials in the client."""
import os
import time
import requests

PROVIDERS = {
    "groq": ("https://api.groq.com/openai/v1/chat/completions", "GROQ_API_KEY"),
    "openrouter": ("https://openrouter.ai/api/v1/chat/completions", "OPENROUTER_API_KEY"),
}
# Model IDs can change upstream. Configure only IDs currently available to your account.
MODELS = {
    "fast": ("groq", "GROQ_FAST_MODEL"),
    "quality": ("groq", "GROQ_QUALITY_MODEL"),
    "qwen": ("groq", "GROQ_QWEN_MODEL"),
    "glm": ("openrouter", "OPENROUTER_GLM_MODEL"),
    "gemma": ("openrouter", "OPENROUTER_GEMMA_MODEL"),
}
DEFAULTS = {"fast":"openai/gpt-oss-20b", "quality":"openai/gpt-oss-120b"}

def available():
    return [name for name, (provider, env) in MODELS.items()
            if os.getenv(env, DEFAULTS.get(name, "")).strip()
            and os.getenv(PROVIDERS[provider][1], "").strip()]

def reply(messages, mode="fast"):
    order = list(dict.fromkeys([mode, "fast", "quality", "qwen", "glm", "gemma"]))
    for name in order:
        if name not in available():
            continue
        provider, env = MODELS[name]
        model = os.getenv(env, DEFAULTS.get(name, "")).strip()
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
        except (requests.RequestException, ValueError, KeyError, IndexError, TypeError):
            continue
    raise RuntimeError("No configured model succeeded")

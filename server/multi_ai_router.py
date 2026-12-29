import os
import time
import requests

URL = "https://openrouter.ai/api/v1/chat/completions"
def available():
    return ["openrouter/free"] if os.getenv("OPENROUTER_API_KEY", "").strip() else []

def reply(messages, mode="fast"):
    key = os.getenv("OPENROUTER_API_KEY", "").strip()
    if not key:
        raise RuntimeError("OPENROUTER_API_KEY missing")
    started = time.monotonic()
    try:
        response = requests.post(URL, headers={"Authorization": "Bearer " + key},
            json={"model": "openrouter/free", "messages": messages, "max_tokens": 1024},
            timeout=(8, 55), allow_redirects=False)
        response.raise_for_status()
        data = response.json()
        answer = data["choices"][0]["message"]["content"]
        if not isinstance(answer, str) or not answer.strip():
            raise ValueError("Empty response")
        return {"reply": answer, "model": data.get("model", "openrouter/free"),
                "elapsed_seconds": round(time.monotonic()-started, 3)}
    except (requests.RequestException, ValueError, KeyError, IndexError, TypeError) as exc:
        raise RuntimeError("Free AI unavailable") from exc

import os
from flask import Flask, request, jsonify
from multi_ai_router import reply, available

app = Flask(__name__)

@app.get("/api/health")
def health():
    return jsonify(ok=True, service="Bale AI", configured_models=available())

@app.post("/api/assistant")
@app.post("/api/chat")
def assistant():
    data = request.get_json(silent=True) or {}
    if not isinstance(data, dict):
        return jsonify(error="Invalid JSON"), 400
    history = data.get("history", [])
    if not isinstance(history, list):
        return jsonify(error="Invalid history"), 400
    prompt = data.get("message", data.get("text", data.get("prompt", "")))
    if not isinstance(prompt, str) or not prompt.strip():
        return jsonify(error="Empty message"), 400
    messages = [{"role":"system","content":"پاسخ را به فارسی روان بده. اگر عملی انجام نشده ادعا نکن."}]
    for item in history[-20:]:
        if isinstance(item, dict) and item.get("role") in ("user","assistant") and isinstance(item.get("content"),str):
            messages.append({"role":item["role"],"content":item["content"][:8000]})
    if messages[-1]["role"] != "user" or messages[-1]["content"] != prompt:
        messages.append({"role":"user","content":prompt[:8000]})
    try:
        result = reply(messages, mode=os.getenv("AI_MODE","fast"))
    except RuntimeError:
        app.logger.warning("No configured model returned an answer")
        return jsonify(error="No configured AI model available"), 503
    return jsonify(result)

if __name__ == "__main__":
    app.run(host="127.0.0.1", port=int(os.getenv("PORT","5000")))

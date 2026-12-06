import os
import requests

api_key = os.getenv("DEEPSEEK_API_KEY")

if not api_key:
    print("❌ 没有读取到 DEEPSEEK_API_KEY")
    exit(1)

print(f"✅ 已读取 API Key，长度: {len(api_key)}")
print(f"Key 前缀: {api_key[:3]}***")  # 不输出完整 Key

url = "https://api.deepseek.com/chat/completions"

headers = {
    "Authorization": f"Bearer {api_key}",
    "Content-Type": "application/json",
}

data = {
    "model": "deepseek-flash",
    "thinking": {"type": "disabled"},
    "messages": [
        {
            "role": "user",
            "content": "只回答：API测试成功"
        }
    ]
}

response = requests.post(
    url,
    headers=headers,
    json=data,
    timeout=30
)

print("HTTP Status:", response.status_code)
print("Response:")
print(response.text)
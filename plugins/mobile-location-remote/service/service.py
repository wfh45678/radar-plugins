#!/usr/bin/env python3
"""手机号段归属地查询服务（零依赖，纯 Python 标准库）。

配套插件：MOBILE_LOCATION_REMOTE（见仓库上层目录）。数据源为号段库 CSV
（与主仓内置插件 MOBILE2LOCATION 同源，每行 5 列：号段前7位,省,市,卡类型,区号）。

接口：
  GET /v1/lookup?phone=13800138000   → {"code":"200","phone":..,"province":..,"city":..,"isp":..,"regionCode":..}
                                       号段未收录 → code=404；参数非法 → code=400
  GET /health                        → {"status":"UP","prefixes":N}

设计要点：
  - 纯标准库（ThreadingHTTPServer），容器内零 pip 安装；
  - 号段全量驻内存（约 33 万条，百 MB 内），O(1) 查询；
  - 手机号/号段不落访问日志（log_message 关闭），隐私红线与插件侧一致；
  - 手机号归一化：去空白/连字符、剥 +86/86 前缀。
"""
import json
import os
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

DATA_FILE = os.environ.get("MOBILE_DATA_FILE", "/app/moble_info.csv")
PORT = int(os.environ.get("MOBILE_SERVICE_PORT", "6590"))


def normalize_phone(raw: str) -> str:
    s = (raw or "").strip().replace(" ", "").replace("-", "")
    if s.startswith("+86"):
        s = s[3:]
    elif s.startswith("86") and len(s) == 13:
        s = s[2:]
    if len(s) == 11 and s.isdigit() and s[0] == "1":
        return s
    return ""


def load_index(path: str) -> dict:
    index = {}
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line:
                continue
            parts = line.split(",")
            if len(parts) == 5 and parts[0]:
                index[parts[0]] = {
                    "province": parts[1],
                    "city": parts[2],
                    "isp": parts[3],
                    "regionCode": parts[4],
                }
    return index


INDEX = load_index(DATA_FILE)


class Handler(BaseHTTPRequestHandler):

    def do_GET(self):
        url = urlparse(self.path)
        if url.path == "/health":
            self._json(200, {"status": "UP", "prefixes": len(INDEX)})
            return
        if url.path != "/v1/lookup":
            self._json(404, {"code": "404", "msg": "not found"})
            return
        phone = normalize_phone(parse_qs(url.query).get("phone", [""])[0])
        if not phone:
            self._json(200, {"code": "400", "msg": "invalid phone"})
            return
        record = INDEX.get(phone[:7])
        if record is None:
            self._json(200, {"code": "404", "msg": "prefix not found", "phone": phone})
            return
        self._json(200, {"code": "200", "msg": "success", "phone": phone, **record})

    def _json(self, status, payload):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, fmt, *args):
        # 隐私红线：访问日志会带 query 里的手机号，一律不落
        pass


if __name__ == "__main__":
    print(f"mobile-locate serving on :{PORT}, prefixes={len(INDEX)}", flush=True)
    ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()

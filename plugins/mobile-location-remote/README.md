# MOBILE_LOCATION_REMOTE（手机号归属地实时查询）

radar-plugins 统一库**首个入驻插件**：调用自建 [mobile-locate](./service/service.py) 号段查询服务，
输出**省份 / 城市 / 运营商 / 区号**四列。对比内置静态号段库插件 MOBILE2LOCATION：
数据服务化（换数据重启服务即可，不动引擎）、多两列输出、新号段可随时补录
（内置库为 2016 年代静态数据，实测 193/197 等新放号段查不到）。

## 服务端部署（mobile-locate，零依赖）

```bash
# 数据：号段库 CSV（与内置插件同源，每行：号段前7位,省,市,卡类型,区号）
# 脚本：service/service.py（纯 Python 标准库，无 pip 依赖）

# 方式一：compose（与引擎同网络，容器内 http://mobile-locate:6590 直达，宿主端口仅绑回环）
#   参考测试服务器 /opt/radar/docker-compose.yml 的 mobile-locate 服务块
#   目录结构：/opt/radar/mobile-locate/{service.py,moble_info.csv}

# 方式二：任意主机裸跑（python3 >= 3.7）
MOBILE_DATA_FILE=./moble_info.csv MOBILE_SERVICE_PORT=6590 python3 service.py
```

接口：`GET /v1/lookup?phone=<11位手机号>` → `{code:200|400|404, province, city, isp, regionCode}`；
`GET /health` → `{status:UP, prefixes:N}`。隐私：服务端访问日志不落手机号。

## 插件参数

| 参数 | 默认 | 说明 |
|------|------|------|
| baseUrl | `http://mobile-locate:6590` | 服务端点；独立部署/跨主机时改此参数 |
| cacheMinutes | `1440` | 归属地数据稳定，默认缓存 24h |

输出列：`PROVINCE` / `CITY` / `ISP` / `REGION_CODE`。

## 隔离语义

- 手机号格式非法 → 本地校验拦截，**零外呼**；
- 号段未收录（服务 code=404）→ `FeatureException`（消息只带号段前缀）；
- 服务故障（非 200 HTTP）→ `FeatureException`；
- 以上均走引擎失败隔离，不阻断事件链路（`destField` 写 `__plugin_error__`）。

## 构建

```bash
# 前置：主仓安装 radar-plugin-api 与 radar-plugin-testkit（见主仓 docs/plugin-dev-guide.md 快速开始）
mvn package    # 产出 target/radar-plugin-mobile-location-remote-1.0.0.jar
```

jar 放入引擎 `plugins/` 目录（重启生效）或管理端「插件管理」页上传（热重载）；
特征工程建 ENRICH 特征选 `MOBILE_LOCATION_REMOTE`，事件字段挂手机号即可接线规则。
若引擎侧插件出访管控为 allowlist 模式，需放行 mobile-locate 服务地址。

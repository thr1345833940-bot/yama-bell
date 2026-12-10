# 离线地名索引

山铃使用国土交通省国土政策局国土数值信息的「行政区域数据（N03，2026 年）」来根据粗略坐标显示日本行政区名称。源数据许可为 CC BY 4.0。仓库中的索引来自 2026-08-04.1 版 GeoJSON，山铃对其做了坐标取整、简化及压缩，保留原始日文行政区名称。

- [行政区域数据的数据说明与授权](https://nlftp.mlit.go.jp/ksj/gml/datalist/KsjTmplt-N03-v3_1.html)
- [都道府县 GeoJSON](https://geo.maderaojen.me/datasets/jp-prefectures/releases/v1/2026-08-04.1/data.geojson) · [市区町村 GeoJSON](https://geo.maderaojen.me/datasets/jp-municipalities/releases/v1/2026-08-04.1/data.geojson)
- [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)

位置误差范围再加 700 米边界余量能落在单个行政区内时，才显示该行政区。地名匹配仅用于展示，附近报告查询依据坐标、误差与半径筛选，可以跨行政区。安卓定位和地名匹配无需向地图服务发送坐标。

重建索引需要 Python 3.12 和 Shapely 2.1.2。生成命令为 `python3 tools/build-admin-index.py prefectures.geojson cities.geojson app/src/main/assets/geo/admin-jp.dat`。脚本会验证两个输入的 SHA-256，使用 0.001 度简化容差。输出约 514 KiB，包含两个层级的边界。

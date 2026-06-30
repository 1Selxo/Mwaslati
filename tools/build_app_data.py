"""Generate Android route/station assets from the authoritative Lines.xlsx."""

from __future__ import annotations

import json
import re
import unicodedata
from pathlib import Path

from openpyxl import load_workbook


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "Lines.xlsx"
ASSETS = ROOT / "app" / "src" / "main" / "assets"


def text(value: object) -> str:
    if value is None:
        return ""
    if isinstance(value, float) and value.is_integer():
        value = int(value)
    return re.sub(r"\s+", " ", str(value).replace("\xa0", " ")).strip(" ،.")


def clean_type(value: object) -> str:
    return text(value).strip("() ")


def split_stops(value: str) -> list[str]:
    return [text(part) for part in re.split(r"\s*[–]\s*|\s*[-]\s+|\s+[-]\s*|\s*[.،]\s*", value) if text(part)]


def core_routes(workbook) -> list[dict[str, object]]:
    sheet = workbook["كل المواصلات"]
    routes: list[dict[str, object]] = []
    for row_number, row in enumerate(sheet.iter_rows(min_row=5, max_col=5, values_only=True), start=5):
        if not any(value is not None and text(value) for value in row):
            continue
        number, kind, start, path, end = row
        route_path = text(path)
        route_start = text(start)
        inferred = False
        if not route_start and route_path:
            route_start = split_stops(route_path)[0]
            inferred = True
        routes.append({
            "id": f"core-{row_number}", "number": text(number), "type": clean_type(kind),
            "start": route_start, "end": text(end), "path": route_path,
            "region": "القاهرة الكبرى", "sourceSheet": sheet.title, "sourceRow": row_number,
            "sourceStartInferred": inferred,
        })
    return routes


def coded_segments(value: str) -> list[tuple[str, str]]:
    matches = list(re.finditer(r"(?<![A-Za-z0-9])([A-Z]{1,3}\d*):", value))
    return [
        (match.group(1), text(value[match.end():(matches[index + 1].start() if index + 1 < len(matches) else len(value))]))
        for index, match in enumerate(matches)
    ]


def city_route(number: str, description: str, region: str, row_number: int, suffix: int) -> dict[str, object]:
    stops = split_stops(description)
    if len(stops) == 1 and " و" in stops[0]:
        stops = [text(part) for part in re.split(r"\s+و", stops[0]) if text(part)]
    return {
        "id": f"city-{row_number}-{suffix}", "number": number, "type": "نقل المدن الجديدة",
        "start": stops[0] if stops else region, "end": stops[-1] if stops else region,
        "path": " . ".join(stops) if stops else text(description), "region": region,
        "sourceSheet": "اكتوبر والمدن الحديدة", "sourceRow": row_number,
        "sourceStartInferred": False,
    }


def city_routes(workbook) -> list[dict[str, object]]:
    sheet = workbook["اكتوبر والمدن الحديدة"]
    region, routes, seen = "المدن الجديدة", [], set()
    for row_number in range(2, sheet.max_row + 1):
        value = text(sheet.cell(row_number, 1).value)
        if not value:
            continue
        if ":" not in value and (value.startswith("مدينة ") or row_number == 2):
            region = "6 أكتوبر وحدائق أكتوبر" if row_number == 2 else value.removeprefix("مدينة ")
            continue
        segments = coded_segments(value)
        if not segments and "مدينة العبور" in value:
            region = "العبور"
            descriptions = re.split(r"،\s*وخط\s+", re.sub(r"^.*?:-\s*خط\s+", "", value))
            segments = [(f"عبور {index + 1}", description) for index, description in enumerate(descriptions)]
        for suffix, (number, description) in enumerate(segments, start=1):
            route = city_route(number, description, region, row_number, suffix)
            key = (route["number"], route["region"], route["path"])
            if key not in seen:
                seen.add(key); routes.append(route)
    return routes


def dms_coordinate(value: str) -> tuple[float, float] | None:
    match = re.search(r"(\d+)°(\d+)'([\d.]+)\"N\s+(\d+)°(\d+)'([\d.]+)\"E", value)
    if not match:
        return None
    lat_d, lat_m, lat_s, lon_d, lon_m, lon_s = map(float, match.groups())
    return lat_d + lat_m / 60 + lat_s / 3600, lon_d + lon_m / 60 + lon_s / 3600


def station_groups(workbook) -> list[dict[str, object]]:
    sheet = workbook["لوكيشن جميع المواقف"]
    stations, pending_names, pending_coordinate = [], [], None
    for row_number in range(2, sheet.max_row + 1):
        value = text(sheet.cell(row_number, 1).value)
        coordinate = dms_coordinate(value)
        if coordinate:
            pending_coordinate = coordinate
        elif value.startswith(("http://", "https://")):
            if pending_names:
                stations.append({
                    "id": f"station-{len(stations) + 1}", "name": pending_names[-1],
                    "aliases": pending_names[:-1], "links": [value],
                    "latitude": pending_coordinate[0] if pending_coordinate else None,
                    "longitude": pending_coordinate[1] if pending_coordinate else None,
                    "sourceRows": list(range(row_number - len(pending_names) - (1 if pending_coordinate else 0), row_number + 1)),
                })
                pending_names, pending_coordinate = [], None
            elif stations:
                stations[-1]["links"].append(value); stations[-1]["sourceRows"].append(row_number)
        else:
            pending_names.append(value)

    merged: dict[str, dict[str, object]] = {}
    for station in stations:
        key = unicodedata.normalize("NFKC", station["name"]).strip().casefold()
        if key not in merged:
            merged[key] = station
        else:
            current = merged[key]
            current["links"] = list(dict.fromkeys(current["links"] + station["links"]))
            current["aliases"] = list(dict.fromkeys(current["aliases"] + station["aliases"]))
            current["sourceRows"] = sorted(set(current["sourceRows"] + station["sourceRows"]))
            if current["latitude"] is None and station["latitude"] is not None:
                current["latitude"], current["longitude"] = station["latitude"], station["longitude"]
    return list(merged.values())


def verify(workbook, routes, stations) -> None:
    core = [route for route in routes if route["id"].startswith("core-")]
    if len(core) != 629:
        raise RuntimeError("Master sheet did not produce all 629 routes")
    if any("�" in json.dumps(route, ensure_ascii=False) for route in routes):
        raise RuntimeError("Replacement characters remain in route data")
    if any(not route[field] for route in routes for field in ("number", "type", "start", "end", "path")):
        raise RuntimeError("A generated route has a required blank field")
    source_links = sum(str(row[0]).startswith("http") for row in workbook["لوكيشن جميع المواقف"].iter_rows(min_row=2, values_only=True))
    generated_links = sum(len(station["links"]) for station in stations)
    if source_links != generated_links:
        raise RuntimeError(f"Station link mismatch: sheet={source_links}, generated={generated_links}")


def main() -> int:
    workbook = load_workbook(SOURCE, read_only=True, data_only=True)
    routes, stations = core_routes(workbook) + city_routes(workbook), station_groups(workbook)
    verify(workbook, routes, stations)
    ASSETS.mkdir(parents=True, exist_ok=True)
    (ASSETS / "routes.json").write_text(json.dumps(routes, ensure_ascii=False, indent=2), encoding="utf-8")
    (ASSETS / "stations.json").write_text(json.dumps(stations, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"Wrote {len(routes)} routes and {len(stations)} stations")
    print(f"Station coordinates: {sum(station['latitude'] is not None for station in stations)}/{len(stations)}")
    return 0


if __name__ == "__main__": raise SystemExit(main())

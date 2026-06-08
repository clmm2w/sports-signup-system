#!/usr/bin/env python3
"""Reset the local sport_event database and seed an end-to-end test dataset.

The script intentionally uses the mysql CLI instead of a Python MySQL package so
it can run in this repository with only openpyxl available from the Codex runtime.
"""

from __future__ import annotations

import argparse
import os
import re
import shutil
import subprocess
import sys
from collections import Counter, defaultdict, OrderedDict
from dataclasses import dataclass
from datetime import date, datetime
from pathlib import Path
from typing import Any

try:
    from openpyxl import load_workbook
except ImportError as exc:  # pragma: no cover - user-facing guard
    raise SystemExit("Missing dependency: openpyxl. Run with the Codex bundled Python runtime.") from exc


REPO_ROOT = Path(__file__).resolve().parents[1]
APP_PROPS = REPO_ROOT / "sign-up-backend/src/main/resources/application.properties"
ATHLETE_XLSX = Path("/Users/chenweiming/Downloads/副本运动员导入数据.xlsx")
CONTEST_XLSX = Path("/Users/chenweiming/Downloads/竞赛项目模板.xlsx")

TRUNCATE_TABLES = [
    "signup_detail",
    "signup_participant_member",
    "signup_participant",
    "signup_coach",
    "signup",
    "contest_group_item",
    "contest_group",
    "contest",
    "event",
    "athlete",
    "coach",
    "user",
    "unit",
]

ID_WEIGHTS = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2]
ID_CHECK_CODES = "10X98765432"


@dataclass
class AthleteSeed:
    id: int
    unit_id: int
    unit_name: str
    name: str
    gender: str
    phone: str
    id_card: str
    birthdate: date


@dataclass
class TemplateGroup:
    project: str
    name: str
    start: date
    end: date
    male_levels: list[str]
    female_levels: list[str]


@dataclass
class GroupSeed:
    id: int
    event_id: int
    contest_id: int
    contest_name: str
    signup_type: str
    name: str
    start: date
    end: date
    male_levels: list[str]
    female_levels: list[str]
    common_levels: list[str]


def infer_signup_type(project: str) -> str:
    if "混双" in project or "混合" in project:
        return "mixed"
    if "团体" in project or "团队" in project:
        return "team"
    return "individual"


def infer_group_seed_key(project: str, signup_type: str) -> str:
    if signup_type == "team":
        return "team"
    if signup_type == "mixed":
        return "mixed"
    if "品势" in project:
        return "individual_pose"
    return "individual"


def cell_text(value: Any) -> str:
    if value is None:
        return ""
    if isinstance(value, datetime):
        return value.date().isoformat()
    if isinstance(value, date):
        return value.isoformat()
    if isinstance(value, float) and value.is_integer():
        return str(int(value))
    return str(value).strip()


def split_items(value: Any) -> list[str]:
    return [item.strip() for item in re.split(r"[,，、;；\n\r]+", cell_text(value)) if item.strip()]


def parse_date_value(value: Any, field_name: str) -> date:
    if isinstance(value, datetime):
        return value.date()
    if isinstance(value, date):
        return value
    text = cell_text(value)
    match = re.search(r"(\d{4})[-/](\d{1,2})[-/](\d{1,2})", text)
    if not match:
        raise ValueError(f"Cannot parse date for {field_name}: {text!r}")
    year, month, day = [int(part) for part in match.groups()]
    return date(year, month, day)


def parse_id_card(id_card: str) -> tuple[date, str]:
    normalized = id_card.strip().upper()
    if not re.fullmatch(r"\d{17}[\dX]", normalized):
        raise ValueError(f"Invalid ID card format: {id_card}")
    total = sum(int(normalized[i]) * ID_WEIGHTS[i] for i in range(17))
    if ID_CHECK_CODES[total % 11] != normalized[-1]:
        raise ValueError(f"Invalid ID card checksum: {id_card}")
    birthdate = datetime.strptime(normalized[6:14], "%Y%m%d").date()
    gender = "男" if int(normalized[16]) % 2 else "女"
    return birthdate, gender


def parse_properties(path: Path) -> dict[str, str]:
    props: dict[str, str] = {}
    for raw_line in path.read_text(encoding="utf-8").splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        props[key.strip()] = value.strip()
    return props


def parse_db_config() -> dict[str, str]:
    props = parse_properties(APP_PROPS)
    url = props["spring.datasource.url"]
    match = re.search(r"jdbc:mysql://([^:/?]+)(?::(\d+))?/([^?]+)", url)
    if not match:
        raise ValueError(f"Unsupported datasource URL: {url}")
    host, port, database = match.groups()
    return {
        "host": host,
        "port": port or "3306",
        "database": database,
        "user": props.get("spring.datasource.username", "root"),
        "password": props.get("spring.datasource.password", ""),
    }


def mysql_args(config: dict[str, str], *, batch: bool = False) -> list[str]:
    mysql_bin = shutil.which(os.environ.get("MYSQL_BIN", "mysql"))
    if not mysql_bin:
        raise SystemExit("mysql CLI not found in PATH.")
    args = [
        mysql_bin,
        "--default-character-set=utf8mb4",
        "-h",
        config["host"],
        "-P",
        config["port"],
        "-u",
        config["user"],
    ]
    if batch:
        args.extend(["--batch", "--raw", "--skip-column-names"])
    args.append(config["database"])
    return args


def run_mysql(config: dict[str, str], sql: str) -> None:
    env = os.environ.copy()
    env["MYSQL_PWD"] = config["password"]
    result = subprocess.run(
        mysql_args(config),
        input=sql,
        text=True,
        env=env,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )
    if result.returncode != 0:
        if result.stdout:
            print(result.stdout)
        if result.stderr:
            print(result.stderr, file=sys.stderr)
        raise SystemExit(result.returncode)


def query_mysql(config: dict[str, str], sql: str) -> list[list[str]]:
    env = os.environ.copy()
    env["MYSQL_PWD"] = config["password"]
    result = subprocess.run(
        mysql_args(config, batch=True),
        input=sql,
        text=True,
        env=env,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )
    if result.returncode != 0:
        if result.stderr:
            print(result.stderr, file=sys.stderr)
        raise SystemExit(result.returncode)
    lines = [line for line in result.stdout.splitlines() if line.strip()]
    return [line.split("\t") for line in lines]


def sql_value(value: Any) -> str:
    if value is None:
        return "NULL"
    if isinstance(value, datetime):
        text = value.strftime("%Y-%m-%d %H:%M:%S")
    elif isinstance(value, date):
        text = value.isoformat()
    else:
        text = str(value)
    text = text.replace("\\", "\\\\").replace("'", "''")
    return f"'{text}'"


def insert_sql(table: str, columns: list[str], rows: list[tuple[Any, ...]]) -> str:
    if not rows:
        return ""
    col_sql = ", ".join(f"`{column}`" for column in columns)
    value_rows = []
    for row in rows:
        value_rows.append("(" + ", ".join(sql_value(value) for value in row) + ")")
    return f"INSERT INTO `{table}` ({col_sql}) VALUES\n" + ",\n".join(value_rows) + ";\n"


def read_athlete_workbook(path: Path) -> tuple[list[str], list[AthleteSeed]]:
    if not path.exists():
        raise FileNotFoundError(path)
    wb = load_workbook(path, data_only=True)
    ws = wb.active
    headers = [cell_text(cell.value) for cell in next(ws.iter_rows(min_row=1, max_row=1))]
    header_index = {name: index for index, name in enumerate(headers) if name}
    required = ["运动员名称", "所属单位", "性别", "联系方式", "身份证号"]
    missing = [name for name in required if name not in header_index]
    if missing:
        raise ValueError(f"Missing athlete workbook columns: {', '.join(missing)}")

    unit_names: OrderedDict[str, None] = OrderedDict()
    raw_rows = []
    seen_cards: set[str] = set()
    for excel_row in ws.iter_rows(min_row=2, values_only=True):
        name = cell_text(excel_row[header_index["运动员名称"]])
        unit_name = cell_text(excel_row[header_index["所属单位"]])
        if not name and not unit_name:
            continue
        gender = cell_text(excel_row[header_index["性别"]])
        phone = cell_text(excel_row[header_index["联系方式"]])
        id_card = cell_text(excel_row[header_index["身份证号"]]).upper()
        birthdate, id_gender = parse_id_card(id_card)
        if gender not in {"男", "女"}:
            gender = id_gender
        if id_card in seen_cards:
            raise ValueError(f"Duplicate athlete ID card: {id_card}")
        seen_cards.add(id_card)
        unit_names.setdefault(unit_name, None)
        raw_rows.append((unit_name, name, gender, phone, id_card, birthdate))

    unit_list = list(unit_names.keys())
    unit_id_map = {name: index + 1 for index, name in enumerate(unit_list)}
    athletes = [
        AthleteSeed(
            id=index + 1,
            unit_id=unit_id_map[unit_name],
            unit_name=unit_name,
            name=name,
            gender=gender,
            phone=phone,
            id_card=id_card,
            birthdate=birthdate,
        )
        for index, (unit_name, name, gender, phone, id_card, birthdate) in enumerate(raw_rows)
    ]
    return unit_list, athletes


def read_contest_template(path: Path) -> list[TemplateGroup]:
    if not path.exists():
        raise FileNotFoundError(path)
    wb = load_workbook(path, data_only=True)
    ws = wb["Sheet1"] if "Sheet1" in wb.sheetnames else wb.active
    grouped: OrderedDict[tuple[str, str, date, date], dict[str, Any]] = OrderedDict()
    for row in ws.iter_rows(min_row=2, values_only=True):
        project = cell_text(row[0]) or "个人竞技"
        gender_text = cell_text(row[1])
        start = parse_date_value(row[2], "年龄段开始")
        end = parse_date_value(row[3], "年龄段结束")
        group_name = cell_text(row[4])
        levels = split_items(row[5])
        if not group_name or not levels:
            continue
        key = (project, group_name, start, end)
        grouped.setdefault(key, {"male": [], "female": []})
        target = "female" if "女" in gender_text else "male"
        for level in levels:
            if level not in grouped[key][target]:
                grouped[key][target].append(level)

    groups = []
    for (project, name, start, end), items in grouped.items():
        groups.append(
            TemplateGroup(
                project=project,
                name=name,
                start=start,
                end=end,
                male_levels=items["male"],
                female_levels=items["female"],
            )
        )
    if not groups:
        raise ValueError("No contest groups parsed from template workbook.")
    return groups


def in_group(athlete: AthleteSeed, group: GroupSeed | TemplateGroup) -> bool:
    return group.start <= athlete.birthdate <= group.end


def find_group(groups: list[GroupSeed], athletes: list[AthleteSeed]) -> GroupSeed | None:
    for group in groups:
        if all(in_group(athlete, group) for athlete in athletes):
            return group
    return None


def first_level_for_athlete(group: GroupSeed, athlete: AthleteSeed) -> str | None:
    levels = group.female_levels if athlete.gender == "女" else group.male_levels
    return levels[0] if levels else None


def second_level_for_athlete(group: GroupSeed, athlete: AthleteSeed) -> str | None:
    levels = group.female_levels if athlete.gender == "女" else group.male_levels
    if len(levels) >= 2:
        return levels[1]
    return levels[0] if levels else None


def build_seed_sql(unit_names: list[str], athletes: list[AthleteSeed], template_groups: list[TemplateGroup]) -> tuple[str, dict[str, int]]:
    sql_parts: list[str] = [
        "SET NAMES utf8mb4;\n",
        "SET FOREIGN_KEY_CHECKS = 0;\n",
    ]
    for table in TRUNCATE_TABLES:
        sql_parts.append(f"TRUNCATE TABLE `{table}`;\n")
    sql_parts.append("SET FOREIGN_KEY_CHECKS = 1;\n")

    unit_rows = [
        (name, "学校", "测试联系人", f"1370000{index + 1:04d}", "浙江省/温州市", f"{name}测试地址")
        for index, name in enumerate(unit_names)
    ]
    sql_parts.append(insert_sql("unit", ["name", "type", "contact_person", "contact_phone", "area", "address"], unit_rows))

    user_rows = [
        ("admin", "123456", "系统管理员", "13900000001", "admin", None, 1),
        ("organizer", "123456", "赛事编排员", "13900000002", "organizer", None, 1),
    ]
    for index, unit_name in enumerate(unit_names, start=1):
        user_rows.append((f"unit{index:03d}", "123456", unit_name, f"1381000{index:04d}", "user", index, 1))
    sql_parts.append(insert_sql("user", ["username", "password", "nickname", "phone", "role", "unit_id", "enabled"], user_rows))

    athlete_rows = [
        (athlete.unit_id, athlete.name, athlete.id_card, athlete.phone, athlete.gender, athlete.birthdate)
        for athlete in athletes
    ]
    sql_parts.append(insert_sql("athlete", ["unit_id", "name", "id_card", "phone", "gender", "birthdate"], athlete_rows))

    coach_rows = []
    for unit_id, unit_name in enumerate(unit_names, start=1):
        coach_rows.extend(
            [
                (unit_id, f"{unit_name}领队", f"136{unit_id:08d}", f"L{unit_id:017d}"[-18:], "领队"),
                (unit_id, f"{unit_name}教练", f"135{unit_id:08d}", f"C{unit_id:017d}"[-18:], "教练"),
                (unit_id, f"{unit_name}工作人员", f"134{unit_id:08d}", f"S{unit_id:017d}"[-18:], "工作人员"),
            ]
        )
    sql_parts.append(insert_sql("coach", ["unit_id", "name", "phone", "id_number", "role"], coach_rows))

    event_rows = [
        (
            "2026 温州青少年综合测试赛（开放报名）",
            "2026-07-05",
            "温州市体育中心",
            "open",
            "approved",
            "温州市体育局",
            2,
            "2026-05-20 08:00:00",
            "2026-06-20 18:00:00",
            "2026-07-05 08:00:00",
            "2026-07-07 18:00:00",
            "0577-10000001",
            1,
        ),
        (
            "2026 温州青少年综合测试赛（报名未开始）",
            "2026-07-20",
            "温州市奥体中心",
            "upcoming",
            "approved",
            "温州市体育局",
            2,
            "2026-06-10 08:00:00",
            "2026-06-30 18:00:00",
            "2026-07-20 08:00:00",
            "2026-07-22 18:00:00",
            "0577-10000002",
            1,
        ),
        (
            "2026 温州青少年综合测试赛（报名已结束）",
            "2026-05-15",
            "温州市体育馆",
            "ended",
            "approved",
            "温州市体育局",
            2,
            "2026-04-01 08:00:00",
            "2026-05-01 18:00:00",
            "2026-05-15 08:00:00",
            "2026-05-17 18:00:00",
            "0577-10000003",
            1,
        ),
        (
            "2026 待审核测试赛事",
            "2026-08-01",
            "温州市测试场馆A",
            "open",
            "pending",
            "温州市体育局",
            2,
            "2026-05-25 08:00:00",
            "2026-06-25 18:00:00",
            "2026-08-01 08:00:00",
            "2026-08-03 18:00:00",
            "0577-10000004",
            1,
        ),
        (
            "2026 驳回测试赛事",
            "2026-08-10",
            "温州市测试场馆B",
            "open",
            "rejected",
            "温州市体育局",
            2,
            "2026-05-25 08:00:00",
            "2026-06-25 18:00:00",
            "2026-08-10 08:00:00",
            "2026-08-12 18:00:00",
            "0577-10000005",
            1,
        ),
    ]
    sql_parts.append(
        insert_sql(
            "event",
            [
                "name",
                "date",
                "location",
                "status",
                "audit_status",
                "host",
                "organizer_id",
                "signup_start",
                "signup_end",
                "game_start",
                "game_end",
                "contact",
                "creator_id",
            ],
            event_rows,
        )
    )

    contest_rows = []
    contest_group_rows = []
    contest_group_item_rows = []
    group_seed: dict[int, dict[str, list[GroupSeed]]] = defaultdict(lambda: defaultdict(list))
    contest_id = 1
    group_id = 1
    projects = list(OrderedDict((group.project, None) for group in template_groups).keys())
    if not any(infer_signup_type(project) == "team" for project in projects):
        projects.append("团体竞技")
    if not any(infer_signup_type(project) == "mixed" for project in projects):
        projects.append("混双")
    age_groups = list(OrderedDict(((group.name, group.start, group.end), group) for group in template_groups).values())

    for event_id in range(1, len(event_rows) + 1):
        contest_ids: dict[str, int] = {}
        for project in projects:
            contest_ids[project] = contest_id
            contest_rows.append((event_id, project))
            contest_id += 1

        for group in template_groups:
            current_id = group_id
            group_id += 1
            male_items = ",".join(group.male_levels)
            female_items = ",".join(group.female_levels)
            contest_group_rows.append((contest_ids[group.project], event_id, group.name, f"{group.start.isoformat()} 至 {group.end.isoformat()}", male_items, female_items))
            signup_type = infer_signup_type(group.project)
            seed_key = infer_group_seed_key(group.project, signup_type)
            group_seed[event_id][seed_key].append(
                GroupSeed(current_id, event_id, contest_ids[group.project], group.project, signup_type, group.name, group.start, group.end, group.male_levels, group.female_levels, [])
            )
            for level in group.male_levels:
                contest_group_item_rows.append((current_id, signup_type, "male", level))
            for level in group.female_levels:
                contest_group_item_rows.append((current_id, signup_type, "female", level))

        if not group_seed[event_id]["team"]:
            for base in age_groups:
                current_id = group_id
                group_id += 1
                contest_group_rows.append((contest_ids["团体竞技"], event_id, base.name, f"{base.start.isoformat()} 至 {base.end.isoformat()}", "团体赛", "团体赛"))
                group_seed[event_id]["team"].append(
                    GroupSeed(current_id, event_id, contest_ids["团体竞技"], "团体竞技", "team", base.name, base.start, base.end, [], [], ["团体赛"])
                )
                contest_group_item_rows.append((current_id, "team", "all", "团体赛"))

        if not group_seed[event_id]["mixed"]:
            mixed_project = next(project for project in projects if infer_signup_type(project) == "mixed")
            for base in age_groups:
                current_id = group_id
                group_id += 1
                contest_group_rows.append((contest_ids[mixed_project], event_id, base.name, f"{base.start.isoformat()} 至 {base.end.isoformat()}", "混双", "混双"))
                group_seed[event_id]["mixed"].append(
                    GroupSeed(current_id, event_id, contest_ids[mixed_project], mixed_project, "mixed", base.name, base.start, base.end, [], [], ["混双"])
                )
                contest_group_item_rows.append((current_id, "mixed", "mixed", "混双"))

            current_id = group_id
            group_id += 1
            contest_group_rows.append((contest_ids["混双"], event_id, base.name, f"{base.start.isoformat()} 至 {base.end.isoformat()}", "混双", "混双"))
            group_seed[event_id]["mixed"].append(
                GroupSeed(current_id, event_id, contest_ids["混双"], "混双", "mixed", base.name, base.start, base.end, [], [], ["混双"])
            )
            contest_group_item_rows.append((current_id, "mixed", "mixed", "混双"))

    sql_parts.append(insert_sql("contest", ["event_id", "name"], contest_rows))
    sql_parts.append(insert_sql("contest_group", ["contest_id", "event_id", "name", "years", "male_items", "female_items"], contest_group_rows))
    sql_parts.append(insert_sql("contest_group_item", ["contest_group_id", "signup_type", "gender_scope", "item_name"], contest_group_item_rows))

    athletes_by_unit: dict[int, list[AthleteSeed]] = defaultdict(list)
    for athlete in athletes:
        athletes_by_unit[athlete.unit_id].append(athlete)

    signup_rows = []
    signup_coach_rows = []
    participant_rows = []
    participant_member_rows = []
    detail_rows = []
    participant_by_identity: dict[tuple[Any, ...], int] = {}
    participant_numbers: Counter[int] = Counter()
    signup_id = 1
    participant_id = 1

    def coach_ids_for_unit(unit_id: int) -> list[int]:
        base = (unit_id - 1) * 3
        return [base + 1, base + 2, base + 3]

    def unit_user_id(unit_id: int) -> int:
        return unit_id + 2

    def next_number(event_id: int) -> str:
        participant_numbers[event_id] += 1
        return f"{participant_numbers[event_id]:03d}"

    def participant_name(signup_type: str, members: list[AthleteSeed]) -> str:
        names = "、".join(member.name for member in members)
        if signup_type == "team":
            return f"团队-{names}"
        if signup_type == "mixed":
            return f"混双-{names}"
        return names

    def add_signup(event_id: int, unit_id: int, status: str, items: list[dict[str, Any]]) -> None:
        nonlocal signup_id, participant_id
        current_signup_id = signup_id
        signup_id += 1
        signup_rows.append((event_id, unit_id, unit_user_id(unit_id), status))
        for coach_id in coach_ids_for_unit(unit_id):
            signup_coach_rows.append((current_signup_id, coach_id))

        for item in items:
            members: list[AthleteSeed] = item["members"]
            signup_type = item["signup_type"]
            roster_ids = sorted(member.id for member in members)
            roster_key = ",".join(str(member_id) for member_id in roster_ids)
            name = item.get("participant_name") or participant_name(signup_type, sorted(members, key=lambda member: member.id))
            identity = (event_id, unit_id, signup_type, name, roster_key)
            if identity not in participant_by_identity:
                participant_by_identity[identity] = participant_id
                participant_rows.append((event_id, unit_id, current_signup_id, signup_type, name, roster_key, next_number(event_id)))
                for member_order, member_id in enumerate(roster_ids, start=1):
                    participant_member_rows.append((participant_id, member_id, member_order))
                participant_id += 1
            current_participant_id = participant_by_identity[identity]
            athlete_id = members[0].id if signup_type == "individual" else None
            detail_rows.append((current_signup_id, athlete_id, current_participant_id, signup_type, item["contest_group_id"], item["item_name"]))

    def individual_items_for(athlete: AthleteSeed, event_id: int) -> list[dict[str, Any]]:
        combat_group = find_group(group_seed[event_id]["individual"], [athlete])
        pose_group = find_group(group_seed[event_id]["individual_pose"], [athlete])
        if not combat_group or not pose_group:
            return []
        combat_level = first_level_for_athlete(combat_group, athlete)
        pose_level = first_level_for_athlete(pose_group, athlete)
        if not combat_level or not pose_level:
            return []
        return [
            {"signup_type": "individual", "members": [athlete], "contest_group_id": combat_group.id, "item_name": combat_level},
            {"signup_type": "individual", "members": [athlete], "contest_group_id": pose_group.id, "item_name": pose_level},
        ]

    def single_individual_item(athlete: AthleteSeed, event_id: int) -> dict[str, Any] | None:
        group = find_group(group_seed[event_id]["individual"], [athlete])
        if not group:
            return None
        level = second_level_for_athlete(group, athlete)
        if not level:
            return None
        return {"signup_type": "individual", "members": [athlete], "contest_group_id": group.id, "item_name": level}

    def team_item(members: list[AthleteSeed], event_id: int) -> dict[str, Any] | None:
        group = find_group(group_seed[event_id]["team"], members)
        if not group:
            return None
        all_male = all(member.gender == "男" for member in members)
        all_female = all(member.gender == "女" for member in members)
        if all_male and group.male_levels:
            level = group.male_levels[0]
        elif all_female and group.female_levels:
            level = group.female_levels[0]
        elif group.common_levels:
            level = group.common_levels[0]
        else:
            return None
        return {"signup_type": "team", "members": members, "contest_group_id": group.id, "item_name": level}

    def mixed_item(members: list[AthleteSeed], event_id: int) -> dict[str, Any] | None:
        group = find_group(group_seed[event_id]["mixed"], members)
        if not group:
            return None
        return {"signup_type": "mixed", "members": members, "contest_group_id": group.id, "item_name": "混双"}

    def find_same_age_same_gender_members(unit_athletes: list[AthleteSeed], min_count: int) -> list[AthleteSeed] | None:
        for group in age_groups:
            for gender in ["男", "女"]:
                matched = [athlete for athlete in unit_athletes if athlete.gender == gender and in_group(athlete, group)]
                if len(matched) >= min_count:
                    return matched[:min_count]
        return None

    def find_mixed_pair(unit_athletes: list[AthleteSeed]) -> list[AthleteSeed] | None:
        for group in age_groups:
            male = next((athlete for athlete in unit_athletes if athlete.gender == "男" and in_group(athlete, group)), None)
            female = next((athlete for athlete in unit_athletes if athlete.gender == "女" and in_group(athlete, group)), None)
            if male and female:
                return [male, female]
        return None

    rich_unit_id = None
    for unit_id, unit_athletes in sorted(athletes_by_unit.items(), key=lambda item: len(item[1]), reverse=True):
        individual = next((athlete for athlete in unit_athletes if individual_items_for(athlete, 1)), None)
        team_members = find_same_age_same_gender_members(unit_athletes, 3) or find_same_age_same_gender_members(unit_athletes, 2)
        mixed_members = find_mixed_pair(unit_athletes)
        team = team_item(team_members, 1) if team_members else None
        mixed = mixed_item(mixed_members, 1) if mixed_members else None
        if individual and team and mixed:
            rich_unit_id = unit_id
            rich_items = individual_items_for(individual, 1)
            add_signup(1, unit_id, "approved", rich_items + [team, mixed])
            break
    if rich_unit_id is None:
        raise ValueError("Could not find a unit suitable for approved individual/team/mixed signup seed data.")

    used_units = {rich_unit_id}
    pending_unit = next(unit_id for unit_id in athletes_by_unit if unit_id not in used_units)
    pending_athlete = next(athlete for athlete in athletes_by_unit[pending_unit] if single_individual_item(athlete, 1))
    add_signup(1, pending_unit, "pending", [single_individual_item(pending_athlete, 1)])
    used_units.add(pending_unit)

    rejected_unit = next(unit_id for unit_id, unit_athletes in athletes_by_unit.items() if unit_id not in used_units and find_mixed_pair(unit_athletes))
    rejected_mixed = mixed_item(find_mixed_pair(athletes_by_unit[rejected_unit]), 1)
    add_signup(1, rejected_unit, "rejected", [rejected_mixed])
    used_units.add(rejected_unit)

    ended_unit = next(unit_id for unit_id in athletes_by_unit if unit_id not in used_units)
    ended_athlete = next(athlete for athlete in athletes_by_unit[ended_unit] if single_individual_item(athlete, 3))
    add_signup(3, ended_unit, "approved", [single_individual_item(ended_athlete, 3)])

    sql_parts.append(insert_sql("signup", ["event_id", "unit_id", "user_id", "status"], signup_rows))
    sql_parts.append(insert_sql("signup_coach", ["signup_id", "coach_id"], signup_coach_rows))
    sql_parts.append(insert_sql("signup_participant", ["event_id", "unit_id", "signup_id", "participant_type", "name", "roster_key", "participant_number"], participant_rows))
    sql_parts.append(insert_sql("signup_participant_member", ["participant_id", "athlete_id", "member_order"], participant_member_rows))
    sql_parts.append(insert_sql("signup_detail", ["signup_id", "athlete_id", "participant_id", "signup_type", "contest_group_id", "item"], detail_rows))

    expected = {
        "unit": len(unit_names),
        "athlete": len(athletes),
        "user": len(user_rows),
        "coach": len(coach_rows),
        "event": len(event_rows),
        "contest": len(contest_rows),
        "contest_group": len(contest_group_rows),
        "contest_group_item": len(contest_group_item_rows),
        "signup": len(signup_rows),
        "signup_participant": len(participant_rows),
        "signup_participant_member": len(participant_member_rows),
        "signup_detail": len(detail_rows),
        "signup_coach": len(signup_coach_rows),
    }
    return "\n".join(sql_parts), expected


def print_current_counts(config: dict[str, str]) -> None:
    select_parts = [f"SELECT '{table}' AS table_name, COUNT(*) AS row_count FROM `{table}`" for table in TRUNCATE_TABLES]
    rows = query_mysql(config, "\nUNION ALL\n".join(select_parts) + ";\n")
    print("Current table counts:")
    for table, count in rows:
        print(f"  {table}: {count}")


def validate_seed(config: dict[str, str], expected: dict[str, int]) -> None:
    print("Seed validation:")
    failures = []
    for table, expected_count in expected.items():
        actual = int(query_mysql(config, f"SELECT COUNT(*) FROM `{table}`;")[0][0])
        status = "OK" if actual == expected_count else "FAIL"
        print(f"  {table}: {actual} expected {expected_count} [{status}]")
        if actual != expected_count:
            failures.append(f"{table} count {actual} != {expected_count}")

    checks = {
        "athlete_orphan_units": "SELECT COUNT(*) FROM athlete a LEFT JOIN unit u ON a.unit_id = u.id WHERE u.id IS NULL;",
        "user_orphan_units": "SELECT COUNT(*) FROM user u LEFT JOIN unit un ON u.unit_id = un.id WHERE u.unit_id IS NOT NULL AND un.id IS NULL;",
        "signup_detail_missing_participant": "SELECT COUNT(*) FROM signup_detail WHERE participant_id IS NULL;",
        "individual_missing_athlete": "SELECT COUNT(*) FROM signup_detail WHERE signup_type = 'individual' AND athlete_id IS NULL;",
        "team_mixed_has_athlete_id": "SELECT COUNT(*) FROM signup_detail WHERE signup_type IN ('team', 'mixed') AND athlete_id IS NOT NULL;",
        "duplicate_participant_numbers": "SELECT COUNT(*) FROM (SELECT event_id, participant_number, COUNT(*) c FROM signup_participant GROUP BY event_id, participant_number HAVING c > 1) x;",
        "participants_without_details": "SELECT COUNT(*) FROM signup_participant p LEFT JOIN signup_detail d ON d.participant_id = p.id WHERE d.id IS NULL;",
    }
    for name, sql in checks.items():
        count = int(query_mysql(config, sql)[0][0])
        status = "OK" if count == 0 else "FAIL"
        print(f"  {name}: {count} [{status}]")
        if count != 0:
            failures.append(f"{name} = {count}")

    if failures:
        raise SystemExit("Validation failed: " + "; ".join(failures))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dry-run", action="store_true", help="Generate and validate seed SQL without executing it.")
    args = parser.parse_args()

    config = parse_db_config()
    unit_names, athletes = read_athlete_workbook(ATHLETE_XLSX)
    template_groups = read_contest_template(CONTEST_XLSX)
    print(f"Parsed athletes: {len(athletes)} rows, {len(unit_names)} units")
    print(f"Parsed contest template groups: {len(template_groups)}")
    print_current_counts(config)

    sql, expected = build_seed_sql(unit_names, athletes, template_groups)
    if args.dry_run:
        print("Dry run complete. No database changes were made.")
        print("Expected counts after execution:")
        for table, count in expected.items():
            print(f"  {table}: {count}")
        return

    print("Resetting and seeding database sport_event...")
    run_mysql(config, sql)
    validate_seed(config, expected)
    print("Done. Test accounts: admin/123456, organizer/123456, unit001..unit048/123456")


if __name__ == "__main__":
    main()

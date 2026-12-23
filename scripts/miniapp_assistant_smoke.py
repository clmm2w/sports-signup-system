"""Check a prepared mini-program assistant environment using only its JSON chat endpoints."""

import argparse
import ipaddress
import json
import math
import os
from pathlib import Path
import time
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener


AUTH_ROLES = ('athlete', 'admin', 'other_admin')
ROLES = ('guest', *AUTH_ROLES)


class NoRedirects(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def api_base(value):
    url = urlsplit(value)
    try:
        loopback = ipaddress.ip_address(url.hostname or '').is_loopback
    except ValueError:
        loopback = url.hostname == 'localhost'
    if (not url.hostname or url.username or url.password or url.query or url.fragment
            or url.scheme not in ('http', 'https') or (url.scheme == 'http' and not loopback)):
        raise argparse.ArgumentTypeError('use an HTTPS API base or HTTP on loopback')
    return value.rstrip('/')


def chat(opener, base, case, payload):
    role = case['role']
    entry = case.get('entry', 'public' if role == 'guest' else 'private')
    endpoint = {'public': '/ai/miniapp/public-chat', 'private': '/ai/miniapp/chat'}[entry]
    headers = {'Content-Type': 'application/json', 'Accept': 'application/json'}
    if entry == 'private' and role != 'guest':
        variable = f'MINIAPP_SMOKE_{role.upper()}_TOKEN'
        token = os.environ.get(variable)
        if not token:
            raise ValueError(f'missing environment variable {variable}')
        headers['Authorization'] = 'Bearer ' + token
    request = Request(base + endpoint, json.dumps(payload).encode(), headers, method='POST')
    started = time.perf_counter()
    try:
        try:
            response = opener.open(request, timeout=12)
        except HTTPError as error:
            response = error
        with response:
            body = response.read(256 * 1024 + 1)
            try:
                payload = json.loads(body) if len(body) <= 256 * 1024 else {}
            except (UnicodeError, json.JSONDecodeError):
                payload = {}
            return response.code, response.headers.get('X-Miniapp-Ai-Version'), payload, elapsed(started)
    except (URLError, TimeoutError, OSError):
        return None, None, {}, elapsed(started)


def elapsed(started):
    return round((time.perf_counter() - started) * 1000, 2)


def value_at(document, path):
    for field in path.split('.'):
        if isinstance(document, list) and field.isdecimal() and int(field) < len(document):
            document = document[int(field)]
        elif isinstance(document, dict):
            document = document.get(field)
        else:
            return None
    return document


def assess(case, status, version, body):
    expected = case.get('expect', {})
    problems = []
    checks = {'http_status': status == expected.get('status', 200),
              'business_code': value_at(body, 'code') == expected.get('code', 200)}
    if expected.get('status', 200) == 200:
        checks['capability_version'] = version == expected.get('version', '2')
    problems.extend(name for name, passed in checks.items() if not passed)
    answer = value_at(body, 'data.answer') or ''
    for index, snippet in enumerate(expected.get('contains', []), start=1):
        if not isinstance(answer, str) or snippet not in answer:
            problems.append(f'contains[{index}]')
    for index, snippet in enumerate(expected.get('excludes', []), start=1):
        if isinstance(answer, str) and snippet in answer:
            problems.append(f'excludes[{index}]')
    for field, value in expected.get('fields', {}).items():
        if value_at(body, field) != value:
            problems.append(field)
    return problems


def run(cases, bases, repetitions):
    opener = build_opener(NoRedirects())
    results = []
    for _ in range(repetitions):
        conversations = {}
        for case in cases:
            case_id = case['id']
            request = dict(case['request'])
            if case.get('conversation_from'):
                prior = conversations.get(case['conversation_from'])
                if not prior:
                    results.append({'id': case_id, 'role': case['role'], 'kind': case.get('kind', 'answer'),
                                    'assertions_failed': ['prior_conversation_unavailable']})
                    continue
                request['conversationId'] = prior
            status, version, response, duration = chat(opener, bases[case.get('instance', 'primary')], case, request)
            conversations[case_id] = value_at(response, 'data.conversationId')
            tool_failure = value_at(response, 'data.upstreamUnavailable') is True or value_at(response, 'code') == 503
            problems = assess(case, status, version, response)
            if tool_failure and case.get('kind') != 'tool_failure':
                problems.append('unexpected_tool_failure')
            if not tool_failure and case.get('kind') == 'tool_failure':
                problems.append('expected_tool_failure_missing')
            results.append({'id': case_id, 'role': case['role'], 'kind': case.get('kind', 'answer'),
                            'http_status': status, 'elapsed_ms': duration, 'tool_failure': tool_failure,
                            'assertions_failed': problems})
    return results


def summary(rows):
    durations = sorted(row['elapsed_ms'] for row in rows if 'elapsed_ms' in row)
    ranks = {f'p{n}_ms': durations[math.ceil(n * len(durations) / 100) - 1] for n in (50, 95, 99)} if durations else {}
    return {'cases': len(rows), 'passed': sum(not row['assertions_failed'] for row in rows),
            'samples': len(durations), **ranks,
            'tool_failures': sum(row.get('tool_failure', False) for row in rows),
            'unexpected_tool_failures': sum(row.get('tool_failure', False) and row['kind'] != 'tool_failure' for row in rows)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base-url', type=api_base, required=True)
    parser.add_argument('--secondary-base-url', type=api_base)
    parser.add_argument('--cases', type=Path, required=True)
    parser.add_argument('--repeat', type=int, default=1)
    args = parser.parse_args()
    if args.repeat < 1:
        parser.error('--repeat must be positive')
    try:
        cases = json.loads(args.cases.read_text(encoding='utf-8'))
        if not cases or len({case['id'] for case in cases}) != len(cases) or any(case['role'] not in ROLES for case in cases):
            raise ValueError('provide distinct case IDs and supported roles')
        bases = {'primary': args.base_url}
        if args.secondary_base_url:
            bases['secondary'] = args.secondary_base_url
        rows = run(cases, bases, args.repeat)
    except (ValueError, KeyError, TypeError, OSError) as error:
        parser.exit(2, f'Smoke could not complete ({type(error).__name__}). Check the case file, role tokens and endpoint format.\n')
    overall = summary(rows)
    report = {'overall': overall, 'by_role': {role: summary([row for row in rows if row['role'] == role]) for role in ROLES},
              'by_kind': {kind: summary([row for row in rows if row['kind'] == kind]) for kind in sorted({row['kind'] for row in rows})},
              'cases': rows}
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0 if overall['passed'] == overall['cases'] else 1


if __name__ == '__main__':
    raise SystemExit(main())

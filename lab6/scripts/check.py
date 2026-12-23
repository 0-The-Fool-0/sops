#!/usr/bin/env python3
"""End-to-end checks through web. Each run leaves two completed demonstration lots."""
import concurrent.futures
import json
import sys
import time
import urllib.error
import urllib.request
from collections import Counter

base = (sys.argv[1] if len(sys.argv) > 1 else "http://127.0.0.1:15600").rstrip("/")


def request(path, data=None, status=200):
    payload = None if data is None else json.dumps(data).encode()
    req = urllib.request.Request(base + "/api/" + path, payload, {"Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=5) as res:
            code, body = res.status, res.read().decode()
    except urllib.error.HTTPError as exc:
        code, body = exc.code, exc.read().decode()
    if status is None:
        return code
    if code != status:
        raise RuntimeError(f"{path}: HTTP {code}, ожидался {status}: {body}")
    return json.loads(body) if code < 400 else body


def wait_for(path, check, timeout=8):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        result = request(path)
        if check(result):
            return result
        time.sleep(0.2)
    raise RuntimeError(f"Не дождались результата для {path}")


def test():
    print("Стенд", base)
    params = dict(title="Графика. Тираж № 1", starting=100, step=10, seconds=120)
    request("lots", dict(params, step=0), 400)
    request("lots", dict(params, title="   "), 400)
    request("lots/999999999/bids", dict(bidder="Анна", amount=110), 404)
    lot = request("lots", params, 201)
    number = lot["id"]
    path = f"lots/{number}"
    print(f"Лот № {number}. Старт 100 BYN, шаг 10 BYN")
    request(path+"/bids", dict(bidder="Анна", amount=109), 409)
    request(path+"/bids", dict(bidder="Анна", amount=110))
    print("109 BYN отклонено, 110 BYN принято")

    def compete(i):
        return request(path+"/bids", dict(bidder=f"Участник {i}", amount=120), None)

    with concurrent.futures.ThreadPoolExecutor(16) as pool:
        codes = Counter(pool.map(compete, range(1, 17)))
    assert codes == {200: 1, 409: 15}, codes
    print("16 одновременных ставок по 120 BYN. HTTP 200 × 1, HTTP 409 × 15")
    final = request(path+"/close", {})
    assert final["closed"] and final["price"] == 120 and final["bids"] == 2
    request(path+"/bids", dict(bidder="Анна", amount=150), 409)
    request(path+"/close", {}, 409)
    events = wait_for(f"events?lot={number}", lambda rows: len(rows) >= 4)
    assert [e["kind"] for e in reversed(events)] == ["LotCreated", "BidPlaced", "BidPlaced", "LotClosed"]
    assert events[0]["actor"] == events[1]["actor"] == final["leader"]
    assert events[0]["price"] == 120
    print(f"Победитель — {final['leader']}, 120 BYN. Поздняя ставка отклонена")
    print("Журнал:", " → ".join(e["kind"] for e in reversed(events)))

    silent = request("lots", dict(params, title="Этюд без ставок", seconds=10), 201)["id"]
    wait_for("lots", lambda rows: any(x["id"] == silent and x["closed"] for x in rows), 16)
    request(f"lots/{silent}/bids", dict(bidder="Анна", amount=110), 409)
    events = wait_for(f"events?lot={silent}", lambda rows: len(rows) >= 2)
    assert len(events) == 2 and events[0]["kind"] == "LotClosed" and not events[0]["actor"]
    print(f"Лот № {silent} автоматически закрыт без победителя через 10 с")
    print("Все проверки пройдены")


if __name__ == "__main__":
    test()

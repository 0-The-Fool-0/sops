const position = document.getElementById("position");
const from = document.getElementById("from");
const to = document.getElementById("to");
const rows = document.getElementById("rows");
const message = document.getElementById("message");

const dialog = document.getElementById("editDialog");
const editForm = document.getElementById("editForm");
const editPlayer = document.getElementById("editPlayer");
const editYear = document.getElementById("editYear");
const editCity = document.getElementById("editCity");
const editState = document.getElementById("editState");
const cancelButton = document.getElementById("cancel");

const api = document.body.dataset.api;
let currentPlayer = null;
let appliedFilters = {};
let latestQuery = 0;

async function loadPositions() {
    const response = await fetch(api + "/positions");

    if (!response.ok) {
        throw new Error("Не удалось загрузить позиции");
    }

    const positions = await response.json();

    for (const item of positions) {
        const option = document.createElement("option");
        option.value = item;
        option.textContent = item;
        position.appendChild(option);
    }
}

function getCurrentFilters() {
    return {
        position: position.value,
        fromYear: from.value === "" ? null : Number(from.value),
        toYear: to.value === "" ? null : Number(to.value)
    };
}

async function loadRoster() {
    message.textContent = "Загрузка...";

    const query = ++latestQuery;
    const filters = getCurrentFilters();
    const params = new URLSearchParams();

    if (position.value !== "") {
        params.set("position", position.value);
    }

    if (from.value !== "") {
        params.set("from", from.value);
    }

    if (to.value !== "") {
        params.set("to", to.value);
    }

    const response = await fetch(
        api + "/roster?" + params.toString()
    );

    if (query !== latestQuery) return;
    if (!response.ok) {
        message.textContent = reason(response.status);
        return;
    }

    const players = await response.json();

    if (query !== latestQuery) return;
    appliedFilters = filters;
    rows.innerHTML = "";

    for (const player of players) {
        const row = document.createElement("tr");

        const year = getYear(player.birthday);

        row.innerHTML = `
            <td>${escapeHTML(player.playerid)}</td>
            <td>${player.jersey}</td>
            <td>${escapeHTML(player.fname)}</td>
            <td>${escapeHTML(player.sname)}</td>
            <td>${escapeHTML(player.position)}</td>
            <td>${year}</td>
            <td>${player.weight}</td>
            <td>${player.height}</td>
            <td>${escapeHTML(player.birthcity)}</td>
            <td>${escapeHTML(player.birthstate)}</td>
            <td>
                <button
                    type="button"
                    class="edit-button"
                >
                    Изменить
                </button>
            </td>
        `;

        row
            .querySelector(".edit-button")
            .addEventListener("click", () => openEditor(player));

        rows.appendChild(row);
    }

    message.textContent = `Найдено записей: ${players.length}`;
}

function openEditor(player) {
    currentPlayer = { ...player, filters: appliedFilters };

    editPlayer.textContent =
        `${player.fname} ${player.sname} (${player.playerid})`;

    editYear.value = getYear(player.birthday);
    editCity.value = player.birthcity;
    editState.value = player.birthstate;

    dialog.showModal();
}

cancelButton.addEventListener("click", () => {
    dialog.close();
});

editForm.addEventListener("submit", (event) => {
    savePlayer(event).catch(showError);
});

async function savePlayer(event) {
    event.preventDefault();

    if (currentPlayer === null) {
        return;
    }

    const filters = currentPlayer.filters;

    const data = {
        birthYear: Number(editYear.value),
        birthCity: editCity.value.trim(),
        birthState: editState.value.trim(),
        position: filters.position,
        fromYear: filters.fromYear,
        toYear: filters.toYear
    };

    const response = await fetch(
        api + "/roster/" + encodeURIComponent(currentPlayer.playerid),
        {
            method: "PUT",
            headers: {
                "Content-Type": "application/json"
            },
            body: JSON.stringify(data)
        }
    );

    if (!response.ok) {
        alert(reason(response.status));
        return;
    }

    dialog.close();
    currentPlayer = null;

    await loadRoster();
}

function reason(status) {
    switch (status) {
        case 400: return "Проверьте годы и обязательные поля.";
        case 404: return "Игрок больше не найден.";
        case 409:
        case 422: return "Запись до или после правки не соответствует фильтру.";
        default: return "Служба игроков недоступна. Код " + status;
    }
}

function getYear(dateString) {
    return Number(dateString.slice(0, 4));
}

function escapeHTML(value) {
    return String(value)
        .replaceAll("&", "&amp;")
        .replaceAll("<", "&lt;")
        .replaceAll(">", "&gt;")
        .replaceAll('"', "&quot;")
        .replaceAll("'", "&#039;");
}

async function start() {
    try {
        await loadPositions();
        await loadRoster();
    } catch (error) {
        message.textContent = "Ошибка подключения: " + error.message;
    }
}

document
    .getElementById("show")
    .addEventListener("click", () => loadRoster().catch(showError));

function showError(error) {
    message.textContent = "Ошибка запроса: " + error.message;
}

start();

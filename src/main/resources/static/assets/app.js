const state = {
    token: localStorage.getItem("tickethub_token"),
    user: null,
    users: [],
    theme: localStorage.getItem("tickethub_theme") || "light"
};
document.documentElement.dataset.theme = state.theme;

async function api(path, options = {}) {
    const headers = {
        "Content-Type": "application/json",
        "ngrok-skip-browser-warning": "true"
    };
    if (state.token) headers.Authorization = "Bearer " + state.token;
    const response = await fetch(path, {
        method: options.method || "GET",
        headers,
        body: options.body ? JSON.stringify(options.body) : undefined
    });
    const text = await response.text();
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch (_) {}
    if (!response.ok) {
        if (response.status === 401) logout();
        throw new Error(data?.message || `HTTP ${response.status}`);
    }
    return data;
}

function logout() {
    state.token = null;
    state.user = null;
    localStorage.removeItem("tickethub_token");
    document.querySelector("#loginView").classList.remove("hidden");
    document.querySelector("#mainView").classList.add("hidden");
    document.querySelector("#accountArea").innerHTML = "";
    document.querySelector("#registerForm").classList.add("hidden");
    document.querySelector("#loginOptions").classList.remove("hidden");
    showLoginMessage("");
}

async function login(username, password) {
    const data = await api("/api/auth/login", {
        method: "POST",
        body: { username, password }
    });
    state.token = data.token;
    localStorage.setItem("tickethub_token", data.token);
    state.user = await api("/api/auth/me");
    showMain();
}

function showLoginMessage(text) {
    document.querySelector("#loginMessage").textContent = text;
}

function showMain() {
    document.querySelector("#loginView").classList.add("hidden");
    document.querySelector("#mainView").classList.remove("hidden");
    document.querySelector("#accountArea").innerHTML =
        `<span>${escapeHtml(state.user.fullName)} (${escapeHtml(state.user.role)})</span>
         <button class="link-button" id="logoutButton" type="button">Logout</button>`;
    document.querySelector("#logoutButton").addEventListener("click", logout);
    document.querySelector("#adminTab").classList.toggle(
        "hidden", state.user.role !== "ADMIN"
    );
    switchTab("events");
}

function switchTab(tab) {
    document.querySelectorAll(".tabs button").forEach(button =>
        button.classList.toggle("active", button.dataset.tab === tab)
    );
    ["events", "reservations", "admin", "token"].forEach(name =>
        document.querySelector(`#${name}Panel`).classList.toggle("hidden", name !== tab)
    );
    if (tab === "events") loadEvents();
    if (tab === "reservations") loadReservations();
    if (tab === "admin") loadAdmin();
    if (tab === "token") loadTokenInspector();
}

async function loadEvents(keyword = "") {
    const panel = document.querySelector("#eventsPanel");
    panel.innerHTML = `<div class="toolbar">
        <input id="eventSearch" placeholder="Search events" value="${escapeHtml(keyword)}">
        <button id="searchEvents">Search</button>
        ${["ADMIN", "ORGANIZER"].includes(state.user.role)
            ? '<button id="createEvent">Create Event</button>' : ""}
    </div><p>Loading events...</p>`;
    document.querySelector("#searchEvents").addEventListener("click", () =>
        loadEvents(document.querySelector("#eventSearch").value)
    );
    document.querySelector("#createEvent")?.addEventListener("click", () => eventModal());
    try {
        const events = await api(
            "/api/events" + (keyword ? `?keyword=${encodeURIComponent(keyword)}` : "")
        );
        panel.innerHTML = panel.querySelector(".toolbar").outerHTML +
            `<div class="grid">${events.map(eventCard).join("")}</div>`;
        document.querySelector("#searchEvents").addEventListener("click", () =>
            loadEvents(document.querySelector("#eventSearch").value)
        );
        document.querySelector("#createEvent")?.addEventListener("click", () => eventModal());
        bindEventActions();
    } catch (error) {
        panel.innerHTML = `<p class="message">${escapeHtml(error.message)}</p>`;
    }
}

function eventCard(event) {
    const percent = event.totalSeats
        ? Math.round(event.availableSeats / event.totalSeats * 100) : 0;
    const canManage = state.user.role === "ADMIN" ||
        (state.user.role === "ORGANIZER" && event.organizerId === state.user.id);
    return `<article class="card">
        <h3>${escapeHtml(event.name)}</h3>
        <p class="muted">${escapeHtml(event.venue)} · ${formatDate(event.eventDate)}</p>
        <p>${escapeHtml(event.description || "")}</p>
        <p><strong>Rs. ${Number(event.ticketPrice).toFixed(2)}</strong></p>
        <p>${event.availableSeats} of ${event.totalSeats} seats available</p>
        <div class="meter"><span style="width:${percent}%"></span></div>
        <div class="card-actions">
            ${state.user.role === "CUSTOMER"
                ? `<button data-reserve="${event.id}" ${event.availableSeats < 1 ? "disabled" : ""}>Book</button>` : ""}
            ${canManage
                ? `<button data-edit-event="${event.id}">Edit</button>` : ""}
            ${state.user.role === "ADMIN"
                ? `<button class="danger" data-delete-event="${event.id}">Delete</button>` : ""}
        </div>
    </article>`;
}

function bindEventActions() {
    document.querySelectorAll("[data-reserve]").forEach(button =>
        button.addEventListener("click", () => reservationModal(button.dataset.reserve))
    );
    document.querySelectorAll("[data-edit-event]").forEach(button =>
        button.addEventListener("click", () => eventModal(button.dataset.editEvent))
    );
    document.querySelectorAll("[data-delete-event]").forEach(button =>
        button.addEventListener("click", async () => {
            if (!confirm("Delete this event?")) return;
            try {
                await api(`/api/events/${button.dataset.deleteEvent}`, { method: "DELETE" });
                notify("Event deleted successfully.", "success");
                await loadEvents();
            } catch (error) { notify(error.message, "error"); }
        })
    );
}

async function eventModal(id = null) {
    let event = null;
    if (id) event = await api(`/api/events/${id}`);
    openModal(`
        <h2>${event ? "Edit Event" : "Create Event"}</h2>
        <form id="eventForm">
            <label>Name<input name="name" required value="${escapeAttr(event?.name || "")}"></label>
            <label>Description<input name="description" value="${escapeAttr(event?.description || "")}"></label>
            <label>Venue<input name="venue" required value="${escapeAttr(event?.venue || "")}"></label>
            <label>Date<input name="eventDate" type="datetime-local" required value="${event ? toLocalDateTime(event.eventDate) : ""}"></label>
            <label>Total seats<input name="totalSeats" type="number" min="1" required value="${event?.totalSeats || 20}"></label>
            <label>Ticket price<input name="ticketPrice" type="number" min="0.01" step="0.01" required value="${event?.ticketPrice || 1000}"></label>
            <div class="modal-actions"><button type="button" data-close>Cancel</button><button class="primary" type="submit">Save</button></div>
        </form>
    `);
    document.querySelector("#eventForm").addEventListener("submit", async e => {
        e.preventDefault();
        const form = new FormData(e.currentTarget);
        const body = {
            name: form.get("name"),
            description: form.get("description"),
            venue: form.get("venue"),
            eventDate: new Date(form.get("eventDate")).toISOString(),
            totalSeats: Number(form.get("totalSeats")),
            ticketPrice: Number(form.get("ticketPrice"))
        };
        try {
            await api(id ? `/api/events/${id}` : "/api/events", {
                method: id ? "PUT" : "POST", body
            });
            closeModal();
            notify(id ? "Event updated successfully." : "Event created successfully.", "success");
            loadEvents();
        } catch (error) { notify(error.message, "error"); }
    });
}

function reservationModal(eventId) {
    openModal(`
        <h2>Book Tickets</h2>
        <form id="reservationForm">
            <label>Number of seats (1-10)
                <input name="seats" type="number" min="1" max="10" value="2" required>
            </label>
            <div class="modal-actions"><button type="button" data-close>Cancel</button><button class="primary" type="submit">Book</button></div>
        </form>
    `);
    document.querySelector("#reservationForm").addEventListener("submit", async e => {
        e.preventDefault();
        const seats = Number(new FormData(e.currentTarget).get("seats"));
        try {
            await api("/api/reservations", {
                method: "POST", body: { eventId, seats }
            });
            closeModal();
            notify("Reservation created successfully.", "success");
            switchTab("reservations");
        } catch (error) { notify(error.message, "error"); }
    });
}

async function loadReservations() {
    const panel = document.querySelector("#reservationsPanel");
    panel.innerHTML = "<p>Loading reservations...</p>";
    try {
        const path = state.user.role === "CUSTOMER"
            ? "/api/reservations/my" : "/api/reservations";
        const reservations = await api(path);
        const eventPromises = reservations.map(r => api(`/api/events/${r.eventId}`).catch(() => null));
        const events = await Promise.all(eventPromises);
        panel.innerHTML = reservations.length
            ? `<table><thead><tr><th>Code</th><th>Event</th><th>Seats</th><th>Amount</th><th>Status</th><th>Actions</th></tr></thead>
               <tbody>${reservations.map((r, i) => `
                    <tr><td>${escapeHtml(r.reservationCode)}</td>
                    <td>${escapeHtml(events[i]?.name || r.eventId)}</td>
                    <td>${r.seats}</td><td>Rs. ${Number(r.totalAmount).toFixed(2)}</td>
                    <td>${r.status}</td><td>
                    ${r.status === "CONFIRMED" && ["CUSTOMER", "ADMIN"].includes(state.user.role)
                        ? `<button class="action-button" data-update-reservation="${r.id}" data-seats="${r.seats}">Change</button>
                           <button class="action-button danger" data-cancel-reservation="${r.id}">Cancel</button>` : ""}
                    </td></tr>`).join("")}</tbody></table>`
            : "<p>No reservations found.</p>";
        bindReservationActions();
    } catch (error) {
        panel.innerHTML = `<p class="message">${escapeHtml(error.message)}</p>`;
    }
}

function bindReservationActions() {
    document.querySelectorAll("[data-update-reservation]").forEach(button =>
        button.addEventListener("click", () => updateReservationModal(
            button.dataset.updateReservation,
            Number(button.dataset.seats)
        ))
    );
    document.querySelectorAll("[data-cancel-reservation]").forEach(button =>
        button.addEventListener("click", async () => {
            if (!confirm("Cancel this reservation?")) return;
            try {
                await api(`/api/reservations/${button.dataset.cancelReservation}`, { method: "DELETE" });
                notify("Reservation cancelled.", "success");
                loadReservations();
                loadEvents();
            } catch (error) { notify(error.message, "error"); }
        })
    );
}

function updateReservationModal(id, currentSeats) {
    openModal(`
        <h2>Change Seat Count</h2>
        <form id="updateReservationForm">
            <label>Seats<input name="seats" type="number" min="1" max="10" required value="${currentSeats}"></label>
            <div class="modal-actions"><button type="button" data-close>Cancel</button><button class="primary" type="submit">Save</button></div>
        </form>
    `);
    document.querySelector("#updateReservationForm").addEventListener("submit", async e => {
        e.preventDefault();
        const seats = Number(new FormData(e.currentTarget).get("seats"));
        try {
            await api(`/api/reservations/${id}`, {
                method: "PUT", body: { seats }
            });
            closeModal();
            notify("Reservation updated.", "success");
            loadReservations();
            loadEvents();
        } catch (error) { notify(error.message, "error"); }
    });
}

async function loadAdmin() {
    const panel = document.querySelector("#adminPanel");
    panel.innerHTML = '<p class="loading" role="status">Loading admin data...</p>';
    try {
        const [users, stats] = await Promise.all([
            api("/api/admin/users"),
            api("/api/admin/stats")
        ]);
        state.users = users;
        panel.innerHTML = `
            <div class="grid">
                <div class="card"><h3>Users</h3><strong>${stats.totalUsers}</strong><p class="muted">${stats.totalAdmins} admins · ${stats.totalOrganizers} organizers · ${stats.totalCustomers} customers</p></div>
                <div class="card"><h3>Events</h3><strong>${stats.totalEvents}</strong></div>
                <div class="card"><h3>Reservations</h3><strong>${stats.totalReservations}</strong><p class="muted">${stats.confirmedReservations} confirmed · ${stats.cancelledReservations} cancelled</p></div>
                <div class="card"><h3>Tickets sold</h3><strong>${stats.ticketsSold}</strong><p class="muted">Rs. ${Number(stats.totalRevenue).toFixed(2)} revenue</p></div>
            </div>
            <div class="section-heading"><h2>User management</h2><button class="primary compact" id="createUser">Add user</button></div>
            <div class="toolbar admin-filter">
                <input id="userSearch" type="search" placeholder="Search username or name">
                <select id="roleFilter" aria-label="Filter users by role">
                    <option value="">All roles</option>
                    <option>ADMIN</option><option>ORGANIZER</option><option>CUSTOMER</option>
                </select>
            </div>
            <div id="usersTable"></div>`;
        document.querySelector("#createUser").addEventListener("click", createUserModal);
        document.querySelector("#userSearch").addEventListener("input", renderUserTable);
        document.querySelector("#roleFilter").addEventListener("change", renderUserTable);
        renderUserTable();
    } catch (error) {
        panel.innerHTML = `<p class="message">${escapeHtml(error.message)}</p>`;
    }
}

function renderUserTable() {
    const table = document.querySelector("#usersTable");
    if (!table) return;
    const term = document.querySelector("#userSearch").value.trim().toLowerCase();
    const role = document.querySelector("#roleFilter").value;
    const users = state.users.filter(user =>
        (!role || user.role === role) &&
        (!term || `${user.username} ${user.fullName}`.toLowerCase().includes(term))
    );
    table.innerHTML = users.length
        ? `<table><thead><tr><th>Username</th><th>Full name</th><th>Role</th><th>Actions</th></tr></thead>
           <tbody>${users.map(user => `
            <tr><td>${escapeHtml(user.username)}</td><td>${escapeHtml(user.fullName)}</td><td><span class="role-badge">${escapeHtml(user.role)}</span></td>
            <td class="table-actions"><button class="action-button" data-edit-user="${escapeAttr(user.id)}">Edit</button>
            <button class="action-button danger" data-delete-user="${escapeAttr(user.id)}" ${user.id === state.user.id ? "disabled title=\"You cannot delete your current account\"" : ""}>Delete</button></td></tr>
           `).join("")}</tbody></table>`
        : '<p class="empty-state">No users match these filters.</p>';
    bindUserActions(users);
}

function createUserModal() {
    openModal(`
        <h2>Add user</h2>
        <form id="createUserForm">
            <label>Username<input name="username" required autocomplete="off" maxlength="50"></label>
            <label>Full name<input name="fullName" required maxlength="100"></label>
            <label>Password<input name="password" type="password" minlength="6" maxlength="72" required autocomplete="new-password"></label>
            <label>Role<select name="role"><option>CUSTOMER</option><option>ORGANIZER</option><option>ADMIN</option></select></label>
            <div class="modal-actions"><button type="button" data-close>Cancel</button><button class="primary compact" type="submit">Create user</button></div>
        </form>
    `);
    document.querySelector("#createUserForm").addEventListener("submit", async event => {
        event.preventDefault();
        const values = Object.fromEntries(new FormData(event.currentTarget));
        try {
            await api("/api/admin/users", { method: "POST", body: values });
            closeModal();
            notify("User created successfully.", "success");
            loadAdmin();
        } catch (error) { notify(error.message, "error"); }
    });
}

function bindUserActions(users) {
    document.querySelectorAll("[data-edit-user]").forEach(button =>
        button.addEventListener("click", () => {
            const user = users.find(u => u.id === button.dataset.editUser);
            openModal(`
                <h2>Edit User</h2>
                <form id="userForm">
                    <label>Full name<input name="fullName" required value="${escapeAttr(user.fullName)}"></label>
                    <label>Role<select name="role"><option>CUSTOMER</option><option>ORGANIZER</option><option>ADMIN</option></select></label>
                    <label>New password (leave blank to keep)<input name="password" type="password"></label>
                    <div class="modal-actions"><button type="button" data-close>Cancel</button><button class="primary" type="submit">Save</button></div>
                </form>
            `);
            document.querySelector("#userForm [name=role]").value = user.role;
            document.querySelector("#userForm").addEventListener("submit", async e => {
                e.preventDefault();
                const form = new FormData(e.currentTarget);
                const body = {
                    fullName: form.get("fullName"),
                    role: form.get("role"),
                    password: form.get("password") || null
                };
                try {
                    await api(`/api/admin/users/${user.id}`, { method: "PUT", body });
                    closeModal();
                    notify("User updated successfully.", "success");
                    loadAdmin();
                } catch (error) { notify(error.message, "error"); }
            });
        })
    );
    document.querySelectorAll("[data-delete-user]").forEach(button =>
        button.addEventListener("click", async () => {
            if (!confirm("Delete this user?")) return;
            try {
                await api(`/api/admin/users/${button.dataset.deleteUser}`, { method: "DELETE" });
                notify("User deleted successfully.", "success");
                loadAdmin();
            } catch (error) { notify(error.message, "error"); }
        })
    );
}

function loadTokenInspector() {
    const panel = document.querySelector("#tokenPanel");
    if (!state.token) {
        panel.innerHTML = '<p class="empty-state">Sign in to inspect your JWT.</p>';
        return;
    }

    let payload;
    try {
        const segment = state.token.split(".")[1];
        const normalized = segment.replace(/-/g, "+").replace(/_/g, "/");
        const binary = atob(normalized.padEnd(Math.ceil(normalized.length / 4) * 4, "="));
        const bytes = Uint8Array.from(binary, character => character.charCodeAt(0));
        payload = JSON.parse(new TextDecoder().decode(bytes));
    } catch (_) {
        panel.innerHTML = '<p class="message">The stored token payload could not be decoded.</p>';
        return;
    }

    const expiresAt = payload.exp ? new Date(payload.exp * 1000) : null;
    const expired = expiresAt ? expiresAt.getTime() <= Date.now() : false;
    panel.innerHTML = `
        <h2>JWT Inspector</h2>
        <p class="muted">This decodes the token payload locally. It does not verify the token signature.</p>
        <div class="token-summary">
            <div class="card"><span class="muted">Subject</span><strong>${escapeHtml(payload.sub || "Not set")}</strong></div>
            <div class="card"><span class="muted">Role claim</span><strong>${escapeHtml(payload.role || "Not set")}</strong></div>
            <div class="card"><span class="muted">Expires</span><strong>${expiresAt ? escapeHtml(expiresAt.toLocaleString()) : "Not set"}</strong></div>
            <div class="card"><span class="muted">Status</span><strong class="${expired ? "text-danger" : "text-success"}">${expired ? "Expired" : "Not expired"}</strong></div>
        </div>
        <label>Decoded payload
            <textarea class="token-payload" readonly rows="8">${escapeHtml(JSON.stringify(payload, null, 2))}</textarea>
        </label>
        <label>Bearer token
            <textarea class="token-payload" readonly rows="4">${escapeHtml(state.token)}</textarea>
        </label>`;
}

function notify(message, type = "info") {
    const region = document.querySelector("#toastRegion");
    const toast = document.createElement("div");
    toast.className = `toast toast-${type}`;
    toast.setAttribute("role", type === "error" ? "alert" : "status");
    toast.textContent = message;
    region.appendChild(toast);
    window.setTimeout(() => toast.remove(), 4500);
}

function openModal(html) {
    const modal = document.querySelector("#modal");
    modal.innerHTML = `<div class="modal-card">${html}</div>`;
    modal.classList.remove("hidden");
    modal.querySelectorAll("[data-close]").forEach(button =>
        button.addEventListener("click", closeModal)
    );
}
function closeModal() { document.querySelector("#modal").classList.add("hidden"); }
function escapeHtml(value) {
    return String(value ?? "").replace(/[&<>"']/g, character =>
        ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#039;" }[character])
    );
}
function escapeAttr(value) { return escapeHtml(value).replace(/`/g, "&#096;"); }
function formatDate(value) { return new Date(value).toLocaleString(); }
function toLocalDateTime(value) {
    const date = new Date(value);
    const offset = date.getTimezoneOffset();
    return new Date(date.getTime() - offset * 60000).toISOString().slice(0, 16);
}

document.querySelectorAll("[data-demo]").forEach(button =>
    button.addEventListener("click", () => {
        const credentials = {
            admin: ["admin", "admin123"],
            organizer: ["organizer", "organizer123"],
            customer: ["customer", "customer123"]
        }[button.dataset.demo];
        document.querySelector("#loginUsername").value = credentials[0];
        document.querySelector("#loginPassword").value = credentials[1];
    })
);
document.querySelector("#loginForm").addEventListener("submit", async event => {
    event.preventDefault();
    try {
        await login(
            document.querySelector("#loginUsername").value,
            document.querySelector("#loginPassword").value
        );
    } catch (error) { showLoginMessage(error.message); }
});
document.querySelector("#showRegister").addEventListener("click", () => {
    document.querySelector("#loginOptions").classList.add("hidden");
    document.querySelector("#registerForm").classList.remove("hidden");
});
document.querySelector("#showLogin").addEventListener("click", () => {
    document.querySelector("#registerForm").classList.add("hidden");
    document.querySelector("#loginOptions").classList.remove("hidden");
});
document.querySelector("#registerForm").addEventListener("submit", async event => {
    event.preventDefault();
    try {
        await api("/api/auth/register", {
            method: "POST",
            body: {
                username: document.querySelector("#registerUsername").value,
                fullName: document.querySelector("#registerFullName").value,
                password: document.querySelector("#registerPassword").value,
                role: "CUSTOMER"
            }
        });
        showLoginMessage("Registration successful. Please log in.");
        document.querySelector("#registerForm").classList.add("hidden");
        document.querySelector("#loginOptions").classList.remove("hidden");
    } catch (error) { showLoginMessage(error.message); }
});
document.querySelectorAll(".tabs button").forEach(button =>
    button.addEventListener("click", () => switchTab(button.dataset.tab))
);
document.querySelector("#themeToggle").addEventListener("click", () => {
    state.theme = state.theme === "dark" ? "light" : "dark";
    document.documentElement.dataset.theme = state.theme;
    localStorage.setItem("tickethub_theme", state.theme);
    document.querySelector("#themeToggle").textContent =
        state.theme === "dark" ? "Light mode" : "Dark mode";
});
document.querySelector("#themeToggle").textContent =
    state.theme === "dark" ? "Light mode" : "Dark mode";
document.querySelector("#brandButton").addEventListener("click", () => {
    if (state.user) switchTab("events");
    else {
        document.querySelector("#loginView").classList.remove("hidden");
        document.querySelector("#mainView").classList.add("hidden");
    }
});

if (state.token) {
    api("/api/auth/me")
        .then(user => { state.user = user; showMain(); })
        .catch(logout);
}

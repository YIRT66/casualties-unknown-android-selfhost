routerAdd("GET", "/api/cu/lookup", (e) => {
    const identity = require(__hooks + "/browser_identity.js");
    const username = e.request.url.query().get("username").trim();
    if (!username || username.length > 64 || /[\u0000-\u001f\u007f-\u009f<>]/.test(username))
        throw new BadRequestError("Invalid username");
    const links = e.app.findRecordsByFilter("browser_accounts", "website_name = {:username}", "", 2, 0, { username });
    if (links.length > 1) throw new BadRequestError("有多个玩家使用该显示名");
    if (links.length) return e.json(200, { id: links[0].getString("account"), username });
    if (!identity.gameUsername(username)) throw new NotFoundError("Unknown player");
    const records = e.app.findRecordsByFilter("users", "username = {:username}", "", 1, 0, { username });
    if (!records.length) throw new NotFoundError("Unknown player");
    const user = records[0];
    return e.json(200, { id: user.id, username: identity.names(e.app, [user.id]).get(user.id) || user.getString("username") });
}, $apis.requireAuth("users"));

routerAdd("GET", "/api/cu/names", (e) => {
    const identity = require(__hooks + "/browser_identity.js");
    const ids = [...new Set(e.request.url.query().get("ids").split(",").filter(Boolean))];
    if (ids.length > 100 || ids.some((id) => !/^[a-z0-9]{15}$/.test(id))) throw new BadRequestError("Invalid player ids");
    const params = Object.fromEntries(ids.map((id, index) => [`id${index}`, id]));
    const filter = ids.map((_, index) => `id = {:id${index}}`).join(" || ");
    const matches = ids.length ? e.app.findRecordsByFilter("users", filter, "", ids.length, 0, params) : [];
    const names = identity.names(e.app, ids);
    return e.json(200, { items: matches.map((record) => ({
        id: record.id, username: names.get(record.id) || record.getString("username"),
    })) });
}, $apis.requireAuth("users"));

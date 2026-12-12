routerAdd("POST", "/api/cu/internal/browser-login", (e) => {
    const key = $os.getenv("CU_BROWSER_LOGIN_KEY");
    if ((e.remoteIP() !== "127.0.0.1" && e.remoteIP() !== "::1") || key.length < 32 ||
        !$security.equal(e.request.header.get("X-Game-Login-Key"), key)) throw new ForbiddenError();
    const identity = require(__hooks + "/browser_identity.js");
    const data = new DynamicModel({ subject: "", name: "" });
    e.bindBody(data);
    if (!/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(data.subject)) throw new BadRequestError();
    let id = "";
    let websiteName = Array.from(data.name.replace(/[\u0000-\u001f\u007f-\u009f<>]/g, "").trim()).slice(0, 32).join("");
    e.app.runInTransaction((tx) => {
        const existing = tx.findRecordsByFilter("browser_accounts", "subject = {:subject}", "", 1, 0,
            { subject: data.subject });
        const link = existing[0] || new Record(tx.findCollectionByNameOrId("browser_accounts"));
        const user = existing.length ? tx.findRecordById("users", link.getString("account"))
            : new Record(tx.findCollectionByNameOrId("users"));
        if (!websiteName) websiteName = link.getString("website_name");

        if (identity.gameUsername(websiteName) && websiteName !== user.getString("username")) {
            const occupied = tx.findRecordsByFilter("users", "username:lower = {:name} && id != {:id}", "", 1, 0,
                { name: websiteName.toLowerCase(), id: user.id });
            if (!occupied.length) user.set("username", websiteName);
        }

        if (!existing.length) {
            if (!user.getString("username")) {
                user.set("username", "web_" + $security.randomStringWithAlphabet(16, "abcdefghijklmnopqrstuvwxyz0123456789"));
            }
            user.setPassword($security.randomString(48));
            tx.save(user);
            link.set("subject", data.subject);
            link.set("account", user.id);
            link.set("website_name", websiteName);
            tx.save(link);
        } else {
            if (user.getString("username") !== user.original().getString("username")) tx.save(user);
            if (websiteName !== link.getString("website_name")) {
                link.set("website_name", websiteName);
                tx.save(link);
            }
        }
        id = user.id;
    });
    const session = e.app.findRecordById("users", id);
    // 旧 Android 客户端会先校验网页登录响应，然后由 auth-refresh 恢复完整显示名。
    if (identity.gameUsername(websiteName)) session.set("username", websiteName);
    return $apis.recordAuthResponse(e, session, "browser");
}, $apis.bodyLimit(1024));

onRecordAuthRefreshRequest((e) => {
    const identity = require(__hooks + "/browser_identity.js");
    const name = identity.names(e.app, [e.record.id]).get(e.record.id);
    if (name) e.record.set("username", name);
    e.next();
}, "users");

routerAdd("POST", "/api/cu/internal/browser-account", (e) => {
    const key = $os.getenv("CU_BROWSER_LOGIN_KEY");
    if ((e.remoteIP() !== "127.0.0.1" && e.remoteIP() !== "::1") || key.length < 32 ||
        !$security.equal(e.request.header.get("X-Game-Login-Key"), key)) throw new ForbiddenError();
    const data = new DynamicModel({ id: "" });
    e.bindBody(data);
    const links = e.app.findRecordsByFilter("browser_accounts", "account = {:id}", "", 1, 0, { id: data.id });
    if (!links.length) throw new NotFoundError();
    return e.json(200, { ok: true, subject: links[0].getString("subject") });
}, $apis.bodyLimit(1024));

routerAdd("POST", "/api/cu/internal/browser-name", (e) => {
    const key = $os.getenv("CU_BROWSER_LOGIN_KEY");
    if ((e.remoteIP() !== "127.0.0.1" && e.remoteIP() !== "::1") || key.length < 32 ||
        !$security.equal(e.request.header.get("X-Game-Login-Key"), key)) throw new ForbiddenError();
    const data = new DynamicModel({ id: "", subject: "", name: "" });
    e.bindBody(data);
    const name = data.name.trim();
    if (!name || Array.from(name).length > 32 || /[\u0000-\u001f\u007f-\u009f<>]/.test(name))
        throw new BadRequestError();
    e.app.runInTransaction((tx) => {
        const links = tx.findRecordsByFilter("browser_accounts", "account = {:id} && subject = {:subject}",
            "", 1, 0, { id: data.id, subject: data.subject });
        if (!links.length) throw new NotFoundError();
        if (links[0].getString("website_name") !== name) {
            links[0].set("website_name", name);
            tx.save(links[0]);
        }
    });
    return e.json(200, { ok: true });
}, $apis.bodyLimit(1024));

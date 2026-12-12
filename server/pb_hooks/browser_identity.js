function names(app, ids) {
    if (!ids.length) return new Map();
    const params = Object.fromEntries(ids.map((id, index) => [`id${index}`, id]));
    const filter = ids.map((_, index) => `account = {:id${index}}`).join(" || ");
    const links = app.findRecordsByFilter("browser_accounts", filter, "", ids.length, 0, params);
    return new Map(links.map((link) => [link.getString("account"), link.getString("website_name")]));
}

function gameUsername(name) {
    return /^[A-Za-z0-9_]{3,20}$/.test(name);
}

module.exports = { names, gameUsername };

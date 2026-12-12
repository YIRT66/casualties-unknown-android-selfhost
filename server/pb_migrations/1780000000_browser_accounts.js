migrate((app) => {
    const users = app.findCollectionByNameOrId("users");
    const links = new Collection({
        type: "base",
        name: "browser_accounts",
        fields: [
            { type: "text", name: "subject", required: true, min: 36, max: 36 },
            { type: "relation", name: "account", required: true, collectionId: users.id, maxSelect: 1, cascadeDelete: true },
        ],
        indexes: [
            "CREATE UNIQUE INDEX idx_browser_subject ON browser_accounts (subject)",
            "CREATE UNIQUE INDEX idx_browser_account ON browser_accounts (account)",
        ],
    });
    app.save(links);
}, (app) => {
    app.delete(app.findCollectionByNameOrId("browser_accounts"));
});

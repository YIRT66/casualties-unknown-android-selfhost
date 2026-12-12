migrate((app) => {
    const users = app.findCollectionByNameOrId("users");
    users.fields.add(new TextField({
        name: "username",
        required: true,
        min: 3,
        max: 20,
        pattern: "^[A-Za-z0-9_]+$",
    }));
    users.addIndex("idx_game_username", true, "username COLLATE NOCASE", "");
    users.fields.getByName("email").required = false;
    users.passwordAuth = { enabled: true, identityFields: ["username", "email"] };
    users.createRule = "";
    users.listRule = null;
    users.viewRule = "id = @request.auth.id";
    users.updateRule = null;
    users.deleteRule = null;
    app.save(users);

    const friends = new Collection({
        type: "base",
        name: "friends",
        listRule: "owner = @request.auth.id || friend = @request.auth.id",
        viewRule: "owner = @request.auth.id || friend = @request.auth.id",
        createRule: "@request.auth.id != '' && owner = @request.auth.id && friend != @request.auth.id && accepted = false",
        updateRule: "@request.auth.id != '' && friend = @request.auth.id && @request.body.owner:changed = false && @request.body.friend:changed = false",
        deleteRule: "owner = @request.auth.id || friend = @request.auth.id",
        fields: [
            { type: "relation", name: "owner", collectionId: users.id, required: true, maxSelect: 1 },
            { type: "relation", name: "friend", collectionId: users.id, required: true, maxSelect: 1 },
            { type: "bool", name: "accepted" },
        ],
        indexes: ["CREATE UNIQUE INDEX idx_game_friends ON friends (owner, friend)"],
    });
    app.save(friends);
});

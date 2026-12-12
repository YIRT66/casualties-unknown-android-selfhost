migrate((app) => {
    const links = app.findCollectionByNameOrId("browser_accounts");
    links.fields.add(new TextField({ name: "website_name", max: 64 }));
    app.save(links);
}, (app) => {
    const links = app.findCollectionByNameOrId("browser_accounts");
    links.fields.removeByName("website_name");
    app.save(links);
});

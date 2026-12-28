package com.panelark.demo

import com.panelark.PanelarkSetup

// Sample data for the plant shop, so the app works before your API is connected.
// To use your own API, pass dataBaseUrl to PanelarkClient and replace sample(...) with the line in the comment above it.
fun PanelarkSetup.demoData() {
    // source("products.list", get("/products"))
    source("products.list", sample("""[
        { "id": "monstera", "name": "Monstera", "price": 35, "photo": "asset:monstera" },
        { "id": "cactus", "name": "Desert cactus", "price": 14, "photo": "asset:cactus" },
        { "id": "snake", "name": "Snake plant", "price": 22, "photo": "asset:snake" },
        { "id": "coin", "name": "Coin plant", "price": 18, "photo": "asset:coin" }
    ]"""))

    // source("products.get", get("/products/{id}"))
    source("products.get", sample("""{ "id": "monstera", "name": "Monstera", "price": 35, "photo": "asset:monstera", "about": "Loves bright rooms. Water once a week." }"""))

    // endpoint("order.create", post("/orders"))
    endpoint("order.create", sample("""{ "ok": true }"""))
}

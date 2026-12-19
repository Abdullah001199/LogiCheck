package com.abdullahaziz.logicheck.data

import org.json.JSONArray
import org.json.JSONObject

object BackupManager {

    suspend fun exportToJson(db: LogiCheckDatabase): String {
        val sheets = db.reviewSheetDao().getAll()
        val itemsBySheet = db.inventoryItemDao().getAll().groupBy { it.sheetId }
        val permits = db.dispatchPermitDao().getAllPermits()
        val permitItemsByPermit = db.dispatchPermitDao().getAllPermitItems().groupBy { it.permitId }

        val root = JSONObject()
        root.put("app", "LogiCheck")
        root.put("schemaVersion", 1)
        root.put("exportedAt", System.currentTimeMillis())

        val sheetsArr = JSONArray()
        for (sheet in sheets) {
            val sObj = JSONObject()
            sObj.put("title", sheet.title)
            sObj.put("createdAt", sheet.createdAt)
            if (sheet.expectedTotal != null) {
                sObj.put("expectedTotal", sheet.expectedTotal)
            }
            val iArr = JSONArray()
            for (item in itemsBySheet[sheet.id].orEmpty()) {
                val iObj = JSONObject()
                iObj.put("orderIndex", item.orderIndex)
                iObj.put("code", item.code)
                iObj.put("description", item.description)
                iObj.put("batch", item.batch)
                iObj.put("requiredQty", item.requiredQty)
                if (item.actualQty != null) {
                    iObj.put("actualQty", item.actualQty)
                }
                iObj.put("isCompleted", item.isCompleted)
                iObj.put("needsReview", item.needsReview)
                iArr.put(iObj)
            }
            sObj.put("items", iArr)
            sheetsArr.put(sObj)
        }
        root.put("sheets", sheetsArr)

        val permitsArr = JSONArray()
        for (permit in permits) {
            val pObj = JSONObject()
            pObj.put("permitNumber", permit.permitNumber)
            pObj.put("driverName", permit.driverName)
            pObj.put("notes", permit.notes)
            pObj.put("createdAt", permit.createdAt)
            pObj.put("totalLines", permit.totalLines)
            pObj.put("totalQty", permit.totalQty)
            val piArr = JSONArray()
            for (pi in permitItemsByPermit[permit.id].orEmpty()) {
                val piObj = JSONObject()
                piObj.put("code", pi.code)
                piObj.put("description", pi.description)
                piObj.put("batches", pi.batches)
                piObj.put("mergedCount", pi.mergedCount)
                piObj.put("totalQty", pi.totalQty)
                piArr.put(piObj)
            }
            pObj.put("items", piArr)
            permitsArr.put(pObj)
        }
        root.put("permits", permitsArr)

        return root.toString(2)
    }

    suspend fun importFromJson(db: LogiCheckDatabase, json: String): Pair<Int, Int> {
        val root = JSONObject(json)
        require(root.optString("app") == "LogiCheck") { "ملف النسخة الاحتياطية غير صالح" }

        var importedSheets = 0
        var importedPermits = 0

        val sheetsArr = root.optJSONArray("sheets") ?: JSONArray()
        for (i in 0 until sheetsArr.length()) {
            val sObj = sheetsArr.getJSONObject(i)
            val expectedTotal = if (sObj.has("expectedTotal") && !sObj.isNull("expectedTotal")) {
                sObj.getLong("expectedTotal")
            } else {
                null
            }
            val sheetId = db.reviewSheetDao().insert(
                ReviewSheet(
                    title = sObj.optString("title", "قائمة مستوردة"),
                    createdAt = sObj.optLong("createdAt", System.currentTimeMillis()),
                    expectedTotal = expectedTotal
                )
            )
            val iArr = sObj.optJSONArray("items") ?: JSONArray()
            val items = mutableListOf<InventoryItem>()
            for (j in 0 until iArr.length()) {
                val iObj = iArr.getJSONObject(j)
                val actualQty = if (iObj.has("actualQty") && !iObj.isNull("actualQty")) {
                    iObj.getLong("actualQty")
                } else {
                    null
                }
                items.add(
                    InventoryItem(
                        sheetId = sheetId,
                        orderIndex = iObj.optInt("orderIndex", j + 1),
                        code = iObj.optString("code", ""),
                        description = iObj.optString("description", ""),
                        batch = iObj.optString("batch", ""),
                        requiredQty = iObj.optLong("requiredQty", 0L),
                        actualQty = actualQty,
                        isCompleted = iObj.optBoolean("isCompleted", false),
                        needsReview = iObj.optBoolean("needsReview", false)
                    )
                )
            }
            if (items.isNotEmpty()) {
                db.inventoryItemDao().insertAll(items)
            }
            importedSheets++
        }

        val permitsArr = root.optJSONArray("permits") ?: JSONArray()
        for (i in 0 until permitsArr.length()) {
            val pObj = permitsArr.getJSONObject(i)
            val piArr = pObj.optJSONArray("items") ?: JSONArray()
            val pItems = mutableListOf<DispatchPermitItem>()
            for (j in 0 until piArr.length()) {
                val piObj = piArr.getJSONObject(j)
                pItems.add(
                    DispatchPermitItem(
                        permitId = 0,
                        code = piObj.optString("code", ""),
                        description = piObj.optString("description", ""),
                        batches = piObj.optString("batches", ""),
                        mergedCount = piObj.optInt("mergedCount", 1),
                        totalQty = piObj.optLong("totalQty", 0L)
                    )
                )
            }
            val permit = DispatchPermit(
                permitNumber = pObj.optString("permitNumber", ""),
                driverName = pObj.optString("driverName", ""),
                notes = pObj.optString("notes", ""),
                createdAt = pObj.optLong("createdAt", System.currentTimeMillis()),
                totalLines = pObj.optInt("totalLines", pItems.size),
                totalQty = pObj.optLong("totalQty", pItems.sumOf { it.totalQty })
            )
            db.dispatchPermitDao().insertPermitWithItems(permit, pItems)
            importedPermits++
        }

        return importedSheets to importedPermits
    }
}

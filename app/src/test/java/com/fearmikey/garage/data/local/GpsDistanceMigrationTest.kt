package com.fearmikey.garage.data.local

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.sql.DriverManager

class GpsDistanceMigrationTest {
    @Test
    fun `v46 trip records keep their data without inventing GPS provenance`() {
        val schema = JsonParser.parseString(
            File("schemas/com.fearmikey.garage.data.local.GarageDatabase/46.json").readText()
        ).asJsonObject.getAsJsonObject("database")
        val trip = schema.getAsJsonArray("entities").map { it.asJsonObject }
            .first { it.get("tableName").asString == "trip_records" }
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { s ->
                s.execute(trip.get("createSql").asString.replace("\${TABLE_NAME}", "trip_records"))
                s.execute("INSERT INTO trip_records (id, vehicleId, startDate, endDate, startOdometer, endOdometer, calculatedDistance, category, reimbursementRate, tollExpense, parkingExpense, notes, isReimbursed) VALUES (1, 1, 1000, 2000, 0, 0, 15, 'PERSONAL', 0, 0, 0, 'old', 0)")
                MIGRATION_46_47_STATEMENTS.forEach { s.execute(it) }
                s.executeQuery("SELECT calculatedDistance, notes, gpsDistanceMeters FROM trip_records WHERE id=1").use {
                    assertTrue(it.next())
                    assertEquals(15.0, it.getDouble(1), 0.0)
                    assertEquals("old", it.getString(2))
                    assertNull(it.getObject(3))
                }
                s.execute("UPDATE trip_records SET gpsDistanceMeters=24140.16 WHERE id=1")
                s.executeQuery("SELECT gpsDistanceMeters FROM trip_records WHERE id=1").use {
                    assertTrue(it.next())
                    assertEquals(24140.16, it.getDouble(1), 0.0001)
                }
            }
        }
        assertEquals(47, GARAGE_DATABASE_VERSION)
        assertTrue(ALL_MANUAL_MIGRATIONS.any { it === MIGRATION_46_47 })
    }
}

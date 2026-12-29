package com.example.expensetracker

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ExpenseDatabase(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        createGroupsTable(db)
        createMembersTable(db)
        createExpensesTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createGroupsTable(db)
            val defaultGroup = ContentValues().apply {
                put(COLUMN_GROUP_NAME, "Personal")
                put(COLUMN_GROUP_CREATED_AT, System.currentTimeMillis())
            }
            val defaultGroupId = db.insertOrThrow(TABLE_GROUPS, null, defaultGroup)
            db.execSQL(
                "ALTER TABLE $TABLE_EXPENSES ADD COLUMN $COLUMN_GROUP_ID INTEGER NOT NULL DEFAULT $defaultGroupId"
            )
        }

        if (oldVersion < 3) {
            createMembersTable(db)
            db.execSQL(
                "ALTER TABLE $TABLE_EXPENSES ADD COLUMN $COLUMN_PAID_BY_MEMBER_ID INTEGER REFERENCES $TABLE_MEMBERS($COLUMN_ID) ON DELETE SET NULL"
            )
            val groups = mutableListOf<Long>()
            db.query(TABLE_GROUPS, arrayOf(COLUMN_ID), null, null, null, null, null).use { cursor ->
                while (cursor.moveToNext()) groups += cursor.getLong(0)
            }
            groups.forEach { groupId ->
                val youId = insertMember(db, groupId, "You")
                val values = ContentValues().apply { put(COLUMN_PAID_BY_MEMBER_ID, youId) }
                db.update(TABLE_EXPENSES, values, "$COLUMN_GROUP_ID = ?", arrayOf(groupId.toString()))
            }
        }
        if (oldVersion < 4) {
            db.execSQL(
                "ALTER TABLE $TABLE_MEMBERS ADD COLUMN $COLUMN_MEMBER_ACTIVE INTEGER NOT NULL DEFAULT 1"
            )
        }
    }

    private fun createGroupsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_GROUPS (
                $COLUMN_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_GROUP_NAME TEXT NOT NULL,
                $COLUMN_GROUP_CREATED_AT INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun createMembersTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_MEMBERS (
                $COLUMN_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_GROUP_ID INTEGER NOT NULL,
                $COLUMN_MEMBER_NAME TEXT NOT NULL,
                $COLUMN_MEMBER_ACTIVE INTEGER NOT NULL DEFAULT 1,
                UNIQUE ($COLUMN_GROUP_ID, $COLUMN_MEMBER_NAME COLLATE NOCASE),
                FOREIGN KEY ($COLUMN_GROUP_ID) REFERENCES $TABLE_GROUPS($COLUMN_ID) ON DELETE CASCADE
            )
            """.trimIndent()
        )
    }

    private fun createExpensesTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_EXPENSES (
                $COLUMN_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_GROUP_ID INTEGER NOT NULL,
                $COLUMN_PAID_BY_MEMBER_ID INTEGER,
                $COLUMN_AMOUNT REAL NOT NULL,
                $COLUMN_CATEGORY TEXT NOT NULL,
                $COLUMN_NOTE TEXT NOT NULL,
                $COLUMN_DATE TEXT NOT NULL,
                FOREIGN KEY ($COLUMN_GROUP_ID) REFERENCES $TABLE_GROUPS($COLUMN_ID) ON DELETE CASCADE,
                FOREIGN KEY ($COLUMN_PAID_BY_MEMBER_ID) REFERENCES $TABLE_MEMBERS($COLUMN_ID) ON DELETE SET NULL
            )
            """.trimIndent()
        )
    }

    fun createGroup(name: String): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val values = ContentValues().apply {
                put(COLUMN_GROUP_NAME, name.trim())
                put(COLUMN_GROUP_CREATED_AT, System.currentTimeMillis())
            }
            val groupId = db.insertOrThrow(TABLE_GROUPS, null, values)
            insertMember(db, groupId, "You")
            db.setTransactionSuccessful()
            return groupId
        } finally {
            db.endTransaction()
        }
    }

    fun addMember(groupId: Long, name: String): Boolean =
        try {
            insertMember(writableDatabase, groupId, name.trim())
            true
        } catch (_: SQLiteConstraintException) {
            false
        }

    fun renameMember(groupId: Long, memberId: Long, newName: String): Boolean =
        try {
            val values = ContentValues().apply { put(COLUMN_MEMBER_NAME, newName.trim()) }
            writableDatabase.update(
                TABLE_MEMBERS,
                values,
                "$COLUMN_ID = ? AND $COLUMN_GROUP_ID = ? AND $COLUMN_MEMBER_ACTIVE = 1",
                arrayOf(memberId.toString(), groupId.toString())
            ) > 0
        } catch (_: SQLiteConstraintException) {
            false
        }

    fun restoreMember(groupId: Long, memberId: Long): Boolean {
        val values = ContentValues().apply { put(COLUMN_MEMBER_ACTIVE, 1) }
        return writableDatabase.update(
            TABLE_MEMBERS,
            values,
            "$COLUMN_ID = ? AND $COLUMN_GROUP_ID = ? AND $COLUMN_MEMBER_ACTIVE = 0",
            arrayOf(memberId.toString(), groupId.toString())
        ) > 0
    }

    fun deleteMember(groupId: Long, memberId: Long): Boolean {
        val db = writableDatabase
        val activeCount = db.rawQuery(
            "SELECT COUNT(*) FROM $TABLE_MEMBERS WHERE $COLUMN_GROUP_ID = ? AND $COLUMN_MEMBER_ACTIVE = 1",
            arrayOf(groupId.toString())
        ).use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }
        if (activeCount <= 1) return false

        val values = ContentValues().apply { put(COLUMN_MEMBER_ACTIVE, 0) }
        return db.update(
            TABLE_MEMBERS,
            values,
            "$COLUMN_ID = ? AND $COLUMN_GROUP_ID = ? AND $COLUMN_MEMBER_ACTIVE = 1",
            arrayOf(memberId.toString(), groupId.toString())
        ) > 0
    }

    private fun insertMember(db: SQLiteDatabase, groupId: Long, name: String): Long {

        val values = ContentValues().apply {
            put(COLUMN_GROUP_ID, groupId)
            put(COLUMN_MEMBER_NAME, name.trim())
        }
        return db.insertOrThrow(TABLE_MEMBERS, null, values)
    }

    fun getMembers(groupId: Long): List<GroupMember> {
        val members = mutableListOf<GroupMember>()
        val sql = """
            SELECT m.$COLUMN_ID, m.$COLUMN_GROUP_ID, m.$COLUMN_MEMBER_NAME,
                   COALESCE(SUM(e.$COLUMN_AMOUNT), 0) AS contribution,
                   m.$COLUMN_MEMBER_ACTIVE
            FROM $TABLE_MEMBERS m
            LEFT JOIN $TABLE_EXPENSES e ON e.$COLUMN_PAID_BY_MEMBER_ID = m.$COLUMN_ID
            WHERE m.$COLUMN_GROUP_ID = ?
            GROUP BY m.$COLUMN_ID, m.$COLUMN_GROUP_ID, m.$COLUMN_MEMBER_NAME, m.$COLUMN_MEMBER_ACTIVE
            ORDER BY m.$COLUMN_ID ASC
        """.trimIndent()
        readableDatabase.rawQuery(sql, arrayOf(groupId.toString())).use { cursor ->
            while (cursor.moveToNext()) {
                members += GroupMember(
                    id = cursor.getLong(0),
                    groupId = cursor.getLong(1),
                    name = cursor.getString(2),
                    contribution = cursor.getDouble(3),
                    isActive = cursor.getInt(4) == 1
                )
            }
        }
        return members
    }

    fun getMemberNames(groupId: Long): Map<Long, String> {
        val names = mutableMapOf<Long, String>()
        readableDatabase.query(
            TABLE_MEMBERS,
            arrayOf(COLUMN_ID, COLUMN_MEMBER_NAME, COLUMN_MEMBER_ACTIVE),
            "$COLUMN_GROUP_ID = ?",
            arrayOf(groupId.toString()),
            null,
            null,
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1)
                names[cursor.getLong(0)] =
                    if (cursor.getInt(2) == 1) name else "$name (removed)"
            }
        }
        return names
    }

    fun getGroups(monthPrefix: String): List<ExpenseGroup> {
        val groups = mutableListOf<ExpenseGroup>()
        val sql = """
            SELECT g.$COLUMN_ID, g.$COLUMN_GROUP_NAME,
                   COUNT(e.$COLUMN_ID) AS expense_count,
                   COALESCE(SUM(CASE WHEN e.$COLUMN_DATE LIKE ? THEN e.$COLUMN_AMOUNT ELSE 0 END), 0) AS monthly_total
            FROM $TABLE_GROUPS g
            LEFT JOIN $TABLE_EXPENSES e ON e.$COLUMN_GROUP_ID = g.$COLUMN_ID
            GROUP BY g.$COLUMN_ID, g.$COLUMN_GROUP_NAME, g.$COLUMN_GROUP_CREATED_AT
            ORDER BY g.$COLUMN_GROUP_CREATED_AT DESC, g.$COLUMN_ID DESC
        """.trimIndent()
        readableDatabase.rawQuery(sql, arrayOf("$monthPrefix%")).use { cursor ->
            while (cursor.moveToNext()) {
                groups += ExpenseGroup(
                    id = cursor.getLong(0),
                    name = cursor.getString(1),
                    expenseCount = cursor.getInt(2),
                    monthlyTotal = cursor.getDouble(3)
                )
            }
        }
        return groups
    }

    fun getGroup(groupId: Long): ExpenseGroup? =
        readableDatabase.query(
            TABLE_GROUPS,
            arrayOf(COLUMN_ID, COLUMN_GROUP_NAME),
            "$COLUMN_ID = ?",
            arrayOf(groupId.toString()),
            null,
            null,
            null
        ).use { cursor ->
            if (!cursor.moveToFirst()) null
            else ExpenseGroup(
                id = cursor.getLong(0),
                name = cursor.getString(1),
                expenseCount = 0,
                monthlyTotal = 0.0
            )
        }

    fun insert(
        groupId: Long,
        paidByMemberId: Long,
        amount: Double,
        category: String,
        note: String,
        date: String
    ): Long {
        val values = ContentValues().apply {
            put(COLUMN_GROUP_ID, groupId)
            put(COLUMN_PAID_BY_MEMBER_ID, paidByMemberId)
            put(COLUMN_AMOUNT, amount)
            put(COLUMN_CATEGORY, category)
            put(COLUMN_NOTE, note)
            put(COLUMN_DATE, date)
        }
        return writableDatabase.insertOrThrow(TABLE_EXPENSES, null, values)
    }

    fun getAll(groupId: Long): List<Expense> {
        val expenses = mutableListOf<Expense>()
        readableDatabase.query(
            TABLE_EXPENSES,
            arrayOf(COLUMN_ID, COLUMN_GROUP_ID, COLUMN_PAID_BY_MEMBER_ID, COLUMN_AMOUNT, COLUMN_CATEGORY, COLUMN_NOTE, COLUMN_DATE),
            "$COLUMN_GROUP_ID = ?",
            arrayOf(groupId.toString()),
            null,
            null,
            "$COLUMN_DATE DESC, $COLUMN_ID DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                expenses += Expense(
                    id = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_ID)),
                    groupId = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_GROUP_ID)),
                    paidByMemberId = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_PAID_BY_MEMBER_ID)),
                    amount = cursor.getDouble(cursor.getColumnIndexOrThrow(COLUMN_AMOUNT)),
                    category = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_CATEGORY)),
                    note = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_NOTE)),
                    date = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_DATE))
                )
            }
        }
        return expenses
    }

    fun update(expense: Expense): Int {
        val values = ContentValues().apply {
            put(COLUMN_PAID_BY_MEMBER_ID, expense.paidByMemberId)
            put(COLUMN_AMOUNT, expense.amount)
            put(COLUMN_CATEGORY, expense.category)
            put(COLUMN_NOTE, expense.note)
            put(COLUMN_DATE, expense.date)
        }
        return writableDatabase.update(
            TABLE_EXPENSES,
            values,
            "$COLUMN_ID = ? AND $COLUMN_GROUP_ID = ?",
            arrayOf(expense.id.toString(), expense.groupId.toString())
        )
    }

    fun delete(groupId: Long, id: Long): Int =
        writableDatabase.delete(
            TABLE_EXPENSES,
            "$COLUMN_ID = ? AND $COLUMN_GROUP_ID = ?",
            arrayOf(id.toString(), groupId.toString())
        )

    private companion object {
        const val DATABASE_NAME = "expenses.db"
        const val DATABASE_VERSION = 4
        const val TABLE_GROUPS = "expense_groups"
        const val TABLE_MEMBERS = "group_members"
        const val TABLE_EXPENSES = "expenses"
        const val COLUMN_ID = "id"
        const val COLUMN_GROUP_ID = "group_id"
        const val COLUMN_GROUP_NAME = "name"
        const val COLUMN_GROUP_CREATED_AT = "created_at"
        const val COLUMN_MEMBER_NAME = "name"
        const val COLUMN_MEMBER_ACTIVE = "is_active"
        const val COLUMN_PAID_BY_MEMBER_ID = "paid_by_member_id"
        const val COLUMN_AMOUNT = "amount"
        const val COLUMN_CATEGORY = "category"
        const val COLUMN_NOTE = "note"
        const val COLUMN_DATE = "date"
    }
}

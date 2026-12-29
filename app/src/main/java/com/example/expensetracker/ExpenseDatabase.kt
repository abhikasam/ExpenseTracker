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
        createPersonalGroupIndex(db)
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
        if (oldVersion >= 3 && oldVersion < 4) {
            db.execSQL(
                "ALTER TABLE $TABLE_MEMBERS ADD COLUMN $COLUMN_MEMBER_ACTIVE INTEGER NOT NULL DEFAULT 1"
            )
        }
        if (oldVersion >= 3 && oldVersion < 5) {
            db.execSQL("ALTER TABLE $TABLE_MEMBERS ADD COLUMN $COLUMN_MEMBER_EMAIL TEXT")
        }
        if (oldVersion >= 2 && oldVersion < 6) {
            db.execSQL("ALTER TABLE $TABLE_GROUPS ADD COLUMN $COLUMN_GROUP_OWNER_UID TEXT")
            db.execSQL("ALTER TABLE $TABLE_GROUPS ADD COLUMN $COLUMN_GROUP_IS_PERSONAL INTEGER NOT NULL DEFAULT 0")
            createPersonalGroupIndex(db)
        }
    }

    private fun createPersonalGroupIndex(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS $INDEX_PERSONAL_GROUP_OWNER ON $TABLE_GROUPS($COLUMN_GROUP_OWNER_UID) WHERE $COLUMN_GROUP_IS_PERSONAL = 1"
        )
    }

    private fun createGroupsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_GROUPS (
                $COLUMN_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_GROUP_NAME TEXT NOT NULL,
                $COLUMN_GROUP_CREATED_AT INTEGER NOT NULL,
                $COLUMN_GROUP_OWNER_UID TEXT,
                $COLUMN_GROUP_IS_PERSONAL INTEGER NOT NULL DEFAULT 0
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
                $COLUMN_MEMBER_EMAIL TEXT,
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

    fun createGroup(name: String, ownerUid: String): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val values = ContentValues().apply {
                put(COLUMN_GROUP_NAME, name.trim())
                put(COLUMN_GROUP_CREATED_AT, System.currentTimeMillis())
                put(COLUMN_GROUP_OWNER_UID, ownerUid)
                put(COLUMN_GROUP_IS_PERSONAL, 0)
            }
            val groupId = db.insertOrThrow(TABLE_GROUPS, null, values)
            insertMember(db, groupId, "You")
            db.setTransactionSuccessful()
            return groupId
        } finally {
            db.endTransaction()
        }
    }

    fun ensurePersonalGroup(ownerUid: String): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.query(
                TABLE_GROUPS,
                arrayOf(COLUMN_ID),
                "$COLUMN_GROUP_OWNER_UID = ? AND $COLUMN_GROUP_IS_PERSONAL = 1",
                arrayOf(ownerUid),
                null,
                null,
                null,
                "1"
            ).use { cursor ->
                if (cursor.moveToFirst()) {
                    db.setTransactionSuccessful()
                    return cursor.getLong(0)
                }
            }

            val values = ContentValues().apply {
                put(COLUMN_GROUP_NAME, "Personal")
                put(COLUMN_GROUP_CREATED_AT, System.currentTimeMillis())
                put(COLUMN_GROUP_OWNER_UID, ownerUid)
                put(COLUMN_GROUP_IS_PERSONAL, 1)
            }
            val groupId = db.insertOrThrow(TABLE_GROUPS, null, values)
            insertMember(db, groupId, "You")
            db.setTransactionSuccessful()
            return groupId
        } finally {
            db.endTransaction()
        }
    }

    private fun isPersonalGroup(db: SQLiteDatabase, groupId: Long): Boolean =
        db.query(
            TABLE_GROUPS,
            arrayOf(COLUMN_GROUP_IS_PERSONAL),
            "$COLUMN_ID = ?",
            arrayOf(groupId.toString()),
            null,
            null,
            null
        ).use { cursor -> cursor.moveToFirst() && cursor.getInt(0) == 1 }

    fun hasMemberEmail(groupId: Long, email: String): Boolean =
        readableDatabase.query(
            TABLE_MEMBERS,
            arrayOf(COLUMN_ID),
            "$COLUMN_GROUP_ID = ? AND $COLUMN_MEMBER_EMAIL = ? COLLATE NOCASE",
            arrayOf(groupId.toString(), email.trim()),
            null,
            null,
            null,
            "1"
        ).use { it.moveToFirst() }

    fun addMember(groupId: Long, email: String, fullName: String): Boolean =
        try {
            val db = writableDatabase
            if (isPersonalGroup(db, groupId)) false else {
                insertMember(db, groupId, fullName.trim(), email.trim())
                true
            }
        } catch (_: SQLiteConstraintException) {
            false
        }

    fun renameMember(groupId: Long, memberId: Long, newName: String): Boolean =
        try {
            val db = writableDatabase
            if (isPersonalGroup(db, groupId)) false else {
                val values = ContentValues().apply { put(COLUMN_MEMBER_NAME, newName.trim()) }
                db.update(
                    TABLE_MEMBERS,
                    values,
                    "$COLUMN_ID = ? AND $COLUMN_GROUP_ID = ? AND $COLUMN_MEMBER_ACTIVE = 1",
                    arrayOf(memberId.toString(), groupId.toString())
                ) > 0
            }
        } catch (_: SQLiteConstraintException) {
            false
        }

    fun restoreMember(groupId: Long, memberId: Long): Boolean {
        val db = writableDatabase
        if (isPersonalGroup(db, groupId)) return false
        val values = ContentValues().apply { put(COLUMN_MEMBER_ACTIVE, 1) }
        return db.update(
            TABLE_MEMBERS,
            values,
            "$COLUMN_ID = ? AND $COLUMN_GROUP_ID = ? AND $COLUMN_MEMBER_ACTIVE = 0",
            arrayOf(memberId.toString(), groupId.toString())
        ) > 0
    }

    fun deleteMember(groupId: Long, memberId: Long): Boolean {
        val db = writableDatabase
        if (isPersonalGroup(db, groupId)) return false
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

    fun deleteMemberPermanently(groupId: Long, memberId: Long): Boolean {
        val db = writableDatabase
        if (isPersonalGroup(db, groupId)) return false

        val memberIsActive = db.query(
            TABLE_MEMBERS,
            arrayOf(COLUMN_MEMBER_ACTIVE),
            "$COLUMN_ID = ? AND $COLUMN_GROUP_ID = ?",
            arrayOf(memberId.toString(), groupId.toString()),
            null,
            null,
            null
        ).use { cursor ->
            if (!cursor.moveToFirst()) return false
            cursor.getInt(0) == 1
        }

        if (memberIsActive) {
            val activeCount = db.rawQuery(
                "SELECT COUNT(*) FROM $TABLE_MEMBERS WHERE $COLUMN_GROUP_ID = ? AND $COLUMN_MEMBER_ACTIVE = 1",
                arrayOf(groupId.toString())
            ).use { cursor ->
                cursor.moveToFirst()
                cursor.getInt(0)
            }
            if (activeCount <= 1) return false
        }

        return db.delete(
            TABLE_MEMBERS,
            "$COLUMN_ID = ? AND $COLUMN_GROUP_ID = ? AND NOT EXISTS (" +
                "SELECT 1 FROM $TABLE_EXPENSES WHERE $TABLE_EXPENSES.$COLUMN_GROUP_ID = ? " +
                "AND $TABLE_EXPENSES.$COLUMN_PAID_BY_MEMBER_ID = $TABLE_MEMBERS.$COLUMN_ID)",
            arrayOf(memberId.toString(), groupId.toString(), groupId.toString())
        ) > 0
    }

    private fun insertMember(
        db: SQLiteDatabase,
        groupId: Long,
        name: String,
        email: String? = null
    ): Long {
        val values = ContentValues().apply {
            put(COLUMN_GROUP_ID, groupId)
            put(COLUMN_MEMBER_NAME, name.trim())
            if (email != null) put(COLUMN_MEMBER_EMAIL, email.trim())
        }
        return db.insertOrThrow(TABLE_MEMBERS, null, values)
    }

    fun getMembers(groupId: Long): List<GroupMember> {
        val members = mutableListOf<GroupMember>()
        val sql = """
            SELECT m.$COLUMN_ID, m.$COLUMN_GROUP_ID, m.$COLUMN_MEMBER_NAME, m.$COLUMN_MEMBER_EMAIL,
                   COALESCE(SUM(e.$COLUMN_AMOUNT), 0) AS contribution,
                   m.$COLUMN_MEMBER_ACTIVE
            FROM $TABLE_MEMBERS m
            LEFT JOIN $TABLE_EXPENSES e ON e.$COLUMN_PAID_BY_MEMBER_ID = m.$COLUMN_ID
            WHERE m.$COLUMN_GROUP_ID = ?
            GROUP BY m.$COLUMN_ID, m.$COLUMN_GROUP_ID, m.$COLUMN_MEMBER_NAME,
                     m.$COLUMN_MEMBER_EMAIL, m.$COLUMN_MEMBER_ACTIVE
            ORDER BY m.$COLUMN_ID ASC
        """.trimIndent()
        readableDatabase.rawQuery(sql, arrayOf(groupId.toString())).use { cursor ->
            while (cursor.moveToNext()) {
                members += GroupMember(
                    id = cursor.getLong(0),
                    groupId = cursor.getLong(1),
                    name = cursor.getString(2),
                    email = cursor.getString(3),
                    contribution = cursor.getDouble(4),
                    isActive = cursor.getInt(5) == 1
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

    fun getGroups(monthPrefix: String, ownerUid: String): List<ExpenseGroup> {
        val groups = mutableListOf<ExpenseGroup>()
        val sql = """
            SELECT g.$COLUMN_ID, g.$COLUMN_GROUP_NAME,
                   COUNT(e.$COLUMN_ID) AS expense_count,
                   COALESCE(SUM(CASE WHEN e.$COLUMN_DATE LIKE ? THEN e.$COLUMN_AMOUNT ELSE 0 END), 0) AS monthly_total,
                   g.$COLUMN_GROUP_IS_PERSONAL, g.$COLUMN_GROUP_OWNER_UID
            FROM $TABLE_GROUPS g
            LEFT JOIN $TABLE_EXPENSES e ON e.$COLUMN_GROUP_ID = g.$COLUMN_ID
            WHERE g.$COLUMN_GROUP_IS_PERSONAL = 0 OR g.$COLUMN_GROUP_OWNER_UID = ?
            GROUP BY g.$COLUMN_ID, g.$COLUMN_GROUP_NAME, g.$COLUMN_GROUP_CREATED_AT,
                     g.$COLUMN_GROUP_IS_PERSONAL, g.$COLUMN_GROUP_OWNER_UID
            ORDER BY g.$COLUMN_GROUP_IS_PERSONAL DESC, g.$COLUMN_GROUP_CREATED_AT DESC, g.$COLUMN_ID DESC
        """.trimIndent()
        readableDatabase.rawQuery(sql, arrayOf("$monthPrefix%", ownerUid)).use { cursor ->
            while (cursor.moveToNext()) {
                groups += ExpenseGroup(
                    id = cursor.getLong(0),
                    name = cursor.getString(1),
                    expenseCount = cursor.getInt(2),
                    monthlyTotal = cursor.getDouble(3),
                    isPersonal = cursor.getInt(4) == 1,
                    ownerUid = cursor.getString(5)
                )
            }
        }
        return groups
    }

    fun getGroup(groupId: Long): ExpenseGroup? =
        readableDatabase.query(
            TABLE_GROUPS,
            arrayOf(COLUMN_ID, COLUMN_GROUP_NAME, COLUMN_GROUP_IS_PERSONAL, COLUMN_GROUP_OWNER_UID),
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
                monthlyTotal = 0.0,
                isPersonal = cursor.getInt(2) == 1,
                ownerUid = cursor.getString(3)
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
        const val DATABASE_VERSION = 6
        const val TABLE_GROUPS = "expense_groups"
        const val INDEX_PERSONAL_GROUP_OWNER = "index_personal_group_owner"
        const val COLUMN_GROUP_OWNER_UID = "owner_uid"
        const val COLUMN_GROUP_IS_PERSONAL = "is_personal"
        const val TABLE_MEMBERS = "group_members"
        const val TABLE_EXPENSES = "expenses"
        const val COLUMN_ID = "id"
        const val COLUMN_GROUP_ID = "group_id"
        const val COLUMN_GROUP_NAME = "name"
        const val COLUMN_GROUP_CREATED_AT = "created_at"
        const val COLUMN_MEMBER_NAME = "name"
        const val COLUMN_MEMBER_EMAIL = "email"
        const val COLUMN_MEMBER_ACTIVE = "is_active"
        const val COLUMN_PAID_BY_MEMBER_ID = "paid_by_member_id"
        const val COLUMN_AMOUNT = "amount"
        const val COLUMN_CATEGORY = "category"
        const val COLUMN_NOTE = "note"
        const val COLUMN_DATE = "date"
    }
}

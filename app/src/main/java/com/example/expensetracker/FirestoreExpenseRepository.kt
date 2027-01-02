package com.example.expensetracker

import android.content.Context
import android.content.pm.ApplicationInfo
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.firestore
import java.util.Date
import java.util.Locale

class FirestoreExpenseRepository(context: Context) {
    private val appContext: Context = context.applicationContext
    private val db: FirebaseFirestore = FirestoreProvider.get(appContext)

    fun upsertUserProfile(uid: String, displayName: String) {
        val trimmed = displayName.trim().take(80)
        if (uid.isBlank() || trimmed.isBlank()) return
        db.collection(COLLECTION_USERS)
            .document(uid)
            .set(
                mapOf(
                    FIELD_USER_DISPLAY_NAME to trimmed,
                    FIELD_USER_UPDATED_AT to FieldValue.serverTimestamp()
                )
            )
    }

    fun ensurePersonalGroup(
        ownerUid: String,
        ownerName: String? = null,
        onComplete: (Result<String>) -> Unit
    ) {
        val groupId = "$PERSONAL_GROUP_PREFIX$ownerUid"
        val groupRef = db.collection(COLLECTION_GROUPS).document(groupId)
        val displayName = resolveCreatorName(ownerName, null)
        groupRef.get()
            .addOnSuccessListener { snapshot ->
                if (snapshot.exists()) {
                    migrateLegacyPersonalOwnerMember(groupRef, ownerUid, displayName) {
                        onComplete(Result.success(groupId))
                    }
                    return@addOnSuccessListener
                }
                val batch = db.batch()
                batch.set(
                    groupRef,
                    mapOf(
                        FIELD_GROUP_NAME to "Personal",
                        FIELD_GROUP_OWNER_UID to ownerUid,
                        FIELD_GROUP_IS_PERSONAL to true,
                        FIELD_GROUP_CREATED_AT to FieldValue.serverTimestamp(),
                        FIELD_GROUP_MEMBER_EMAILS to emptyList<String>()
                    )
                )
                batch.set(
                    groupRef.collection(COLLECTION_MEMBERS).document(ownerUid),
                    mapOf(
                        FIELD_MEMBER_NAME to displayName,
                        FIELD_MEMBER_NAME_LOWER to displayName.lowercase(Locale.ROOT),
                        FIELD_MEMBER_EMAIL to null,
                        FIELD_MEMBER_USER_UID to ownerUid,
                        FIELD_MEMBER_ACTIVE to true,
                        FIELD_MEMBER_CREATED_AT to FieldValue.serverTimestamp()
                    )
                )
                batch.commit()
                    .addOnSuccessListener { onComplete(Result.success(groupId)) }
                    .addOnFailureListener { error -> onComplete(Result.failure(error)) }
            }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun createGroup(
        name: String,
        ownerUid: String,
        ownerName: String? = null,
        ownerEmail: String? = null,
        isMultiFamily: Boolean = false,
        onComplete: (Result<String>) -> Unit
    ) {
        val trimmedName = name.trim()
        val normalizedOwnerEmail = ownerEmail?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val creatorName = resolveCreatorName(ownerName, normalizedOwnerEmail)
        val groupRef = db.collection(COLLECTION_GROUPS).document()
        val safeGroupRef = if (groupRef.id.startsWith(PERSONAL_GROUP_PREFIX)) {
            db.collection(COLLECTION_GROUPS).document("g_${groupRef.id}")
        } else {
            groupRef
        }
        val initialEmails = if (normalizedOwnerEmail != null) listOf(normalizedOwnerEmail) else emptyList()
        val batch = db.batch()
        batch.set(
            safeGroupRef,
            mapOf(
                FIELD_GROUP_NAME to trimmedName,
                FIELD_GROUP_OWNER_UID to ownerUid,
                FIELD_GROUP_OWNER_EMAIL to normalizedOwnerEmail,
                FIELD_GROUP_MEMBER_COUNT to 1,
                FIELD_GROUP_IS_PERSONAL to false,
                FIELD_GROUP_IS_MULTI_FAMILY to isMultiFamily,
                FIELD_GROUP_CREATED_AT to FieldValue.serverTimestamp(),
                FIELD_GROUP_MEMBER_EMAILS to initialEmails
            )
        )
        val memberData = mutableMapOf<String, Any?>(
            FIELD_MEMBER_NAME to creatorName,
            FIELD_MEMBER_NAME_LOWER to creatorName.lowercase(Locale.ROOT),
            FIELD_MEMBER_EMAIL to normalizedOwnerEmail,
            FIELD_MEMBER_USER_UID to ownerUid,
            FIELD_MEMBER_ACTIVE to true,
            FIELD_MEMBER_CREATED_AT to FieldValue.serverTimestamp()
        )
        if (isMultiFamily) {
            val defaultFamilyName = "Group 1"
            val familyRef = safeGroupRef.collection(COLLECTION_FAMILIES).document()
            batch.set(
                familyRef,
                mapOf(
                    FIELD_FAMILY_NAME to defaultFamilyName,
                    FIELD_FAMILY_NAME_LOWER to defaultFamilyName.lowercase(Locale.ROOT),
                    FIELD_FAMILY_CREATED_AT to FieldValue.serverTimestamp()
                )
            )
            memberData[FIELD_MEMBER_FAMILY_ID] = familyRef.id
            memberData[FIELD_MEMBER_FAMILY] = defaultFamilyName
            memberData[FIELD_MEMBER_SPLIT_RATIO] = 1.0
        }
        batch.set(safeGroupRef.collection(COLLECTION_MEMBERS).document(ownerUid), memberData)
        batch.commit()
            .addOnSuccessListener { onComplete(Result.success(safeGroupRef.id)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun getGroups(
        monthPrefix: String,
        ownerUid: String,
        email: String?,
        onComplete: (Result<List<ExpenseGroup>>) -> Unit
    ) {
        val ownedTask = db.collection(COLLECTION_GROUPS)
            .whereEqualTo(FIELD_GROUP_OWNER_UID, ownerUid)
            .get()
        val normalizedEmail = email?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val tasks = mutableListOf(ownedTask)
        if (normalizedEmail.isNotBlank()) {
            tasks += db.collection(COLLECTION_GROUPS)
                .whereArrayContains(FIELD_GROUP_MEMBER_EMAILS, normalizedEmail)
                .get()
        }

        Tasks.whenAllSuccess<QuerySnapshot>(tasks)
            .addOnSuccessListener { snapshots ->
                val docsById = LinkedHashMap<String, DocumentSnapshot>()
                snapshots.forEach { snapshot ->
                    snapshot.documents.forEach { doc -> docsById[doc.id] = doc }
                }
                if (docsById.isEmpty()) {
                    onComplete(Result.success(emptyList()))
                    return@addOnSuccessListener
                }

                val expenseTasks = docsById.keys.map { groupId ->
                    db.collection(COLLECTION_GROUPS)
                        .document(groupId)
                        .collection(COLLECTION_EXPENSES)
                        .get()
                }
                Tasks.whenAllComplete(expenseTasks)
                    .addOnSuccessListener {
                        val groups = docsById.entries.mapIndexed { index, (_, doc) ->
                            val expenseSnapshot = expenseTasks[index]
                                .takeIf { it.isSuccessful }
                                ?.result
                            val expenseDocs = expenseSnapshot?.documents.orEmpty()
                                .filter { it.getBoolean(FIELD_EXPENSE_IS_SETTLEMENT) != true }
                            val totalSpent = expenseDocs
                                .sumOf { it.getDouble(FIELD_EXPENSE_AMOUNT) ?: 0.0 }
                            val monthDocs = expenseDocs.filter {
                                it.getString(FIELD_EXPENSE_DATE)?.startsWith(monthPrefix) == true
                            }
                            val thisMonthTotal = monthDocs
                                .sumOf { it.getDouble(FIELD_EXPENSE_AMOUNT) ?: 0.0 }
                            val lastExpenseDate = expenseDocs
                                .mapNotNull { it.getString(FIELD_EXPENSE_DATE)?.takeIf { d -> d.isNotBlank() } }
                                .maxOrNull()
                            doc.toExpenseGroup(
                                expenseCount = expenseDocs.size,
                                monthlyTotal = totalSpent,
                                thisMonthTotal = thisMonthTotal,
                                thisMonthExpenseCount = monthDocs.size,
                                lastExpenseDate = lastExpenseDate
                            )
                        }.sortedWith(
                            compareByDescending<ExpenseGroup> { it.isPersonal }
                                .thenByDescending { it.createdAtMillis }
                                .thenByDescending { it.id }
                        )
                        onComplete(Result.success(groups))
                    }
                    .addOnFailureListener { error -> onComplete(Result.failure(error)) }
            }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun getGroupDetails(groupId: String, onComplete: (Result<GroupDetails?>) -> Unit) {
        val groupRef = db.collection(COLLECTION_GROUPS).document(groupId)
        val groupTask = groupRef.get()
        val membersTask = groupRef.collection(COLLECTION_MEMBERS).get()
        val expensesTask = groupRef.collection(COLLECTION_EXPENSES).get()
        val familiesTask = groupRef.collection(COLLECTION_FAMILIES).get()

        Tasks.whenAllComplete(groupTask, membersTask, expensesTask, familiesTask)
            .addOnSuccessListener {
                if (!groupTask.isSuccessful) {
                    onComplete(Result.failure(groupTask.exception ?: IllegalStateException("Couldn't load group.")))
                    return@addOnSuccessListener
                }
                val groupDoc = groupTask.result
                if (groupDoc == null || !groupDoc.exists()) {
                    onComplete(Result.success(null))
                    return@addOnSuccessListener
                }
                if (!membersTask.isSuccessful) {
                    onComplete(Result.failure(membersTask.exception ?: IllegalStateException("Couldn't load members.")))
                    return@addOnSuccessListener
                }
                if (!expensesTask.isSuccessful) {
                    onComplete(Result.failure(expensesTask.exception ?: IllegalStateException("Couldn't load expenses.")))
                    return@addOnSuccessListener
                }

                val families = familiesTask.takeIf { it.isSuccessful }?.result?.documents.orEmpty().map { doc ->
                    GroupFamily(
                        id = doc.id,
                        groupId = groupId,
                        name = doc.getString(FIELD_FAMILY_NAME).orEmpty(),
                        customRatio = doc.getDouble(FIELD_FAMILY_CUSTOM_RATIO)?.takeIf { it > 0.0 },
                        createdAtMillis = doc.getTimestamp(FIELD_FAMILY_CREATED_AT)?.toDate()?.time ?: 0L
                    )
                }.sortedWith(
                    compareBy<GroupFamily> { it.createdAtMillis }
                        .thenBy { it.name.lowercase(Locale.ROOT) }
                        .thenBy { it.id }
                )

                val expenses = expensesTask.result.documents.map { doc ->
                    val parsedShares = parseShareList(doc.get(FIELD_EXPENSE_SPLIT_SHARES))
                    val parsedPayers = parseShareList(doc.get(FIELD_EXPENSE_SPLIT_PAYERS))
                    Expense(
                        id = doc.id,
                        groupId = groupId,
                        paidByMemberId = doc.getString(FIELD_EXPENSE_PAID_BY_MEMBER_ID).orEmpty(),
                        amount = doc.getDouble(FIELD_EXPENSE_AMOUNT) ?: 0.0,
                        category = doc.getString(FIELD_EXPENSE_CATEGORY).orEmpty(),
                        note = doc.getString(FIELD_EXPENSE_NOTE).orEmpty(),
                        date = doc.getString(FIELD_EXPENSE_DATE).orEmpty(),
                        paidByUserUid = doc.getString(FIELD_EXPENSE_PAID_BY_USER_UID),
                        splitId = doc.getString(FIELD_EXPENSE_SPLIT_ID),
                        subcategory = doc.getString(FIELD_EXPENSE_SUBCATEGORY)?.takeIf { it.isNotBlank() },
                        expenseType = doc.getString(FIELD_EXPENSE_TYPE)?.takeIf { it.isNotBlank() },
                        splitShares = parsedShares,
                        splitPayers = parsedPayers,
                        createdAtMillis = doc.getTimestamp(FIELD_EXPENSE_CREATED_AT)?.toDate()?.time ?: 0L,
                        updatedAtMillis = doc.getTimestamp(FIELD_EXPENSE_UPDATED_AT)?.toDate()?.time ?: 0L,
                        createdByUid = doc.getString(FIELD_EXPENSE_CREATED_BY_UID)?.takeIf { it.isNotBlank() },
                        createdByName = doc.getString(FIELD_EXPENSE_CREATED_BY_NAME)?.takeIf { it.isNotBlank() },
                        updatedByUid = doc.getString(FIELD_EXPENSE_UPDATED_BY_UID)?.takeIf { it.isNotBlank() },
                        updatedByName = doc.getString(FIELD_EXPENSE_UPDATED_BY_NAME)?.takeIf { it.isNotBlank() },
                        editCount = (doc.getLong(FIELD_EXPENSE_EDIT_COUNT) ?: 0L).toInt().coerceAtLeast(0),
                        lastEditChanges = (doc.get(FIELD_EXPENSE_LAST_EDIT_CHANGES) as? List<*>)
                            ?.mapNotNull { (it as? String)?.takeIf { s -> s.isNotBlank() } }
                            .orEmpty(),
                        isSettlement = doc.getBoolean(FIELD_EXPENSE_IS_SETTLEMENT) ?: false,
                        paymentMethod = doc.getString(FIELD_EXPENSE_PAYMENT_METHOD)?.takeIf { it.isNotBlank() }
                    )
                }.sortedWith(
                    compareByDescending<Expense> { it.date }
                        .thenByDescending { it.createdAtMillis }
                        .thenByDescending { it.id }
                )

                val contributionsByMember = mutableMapOf<String, Double>()
                expenses.forEach { expense ->
                    if (expense.isSettlement) return@forEach
                    expense.resolvedPayers.forEach { payer ->
                        contributionsByMember[payer.memberId] =
                            (contributionsByMember[payer.memberId] ?: 0.0) + payer.amount
                    }
                }

                val members = membersTask.result.documents.map { doc ->
                    GroupMember(
                        id = doc.id,
                        groupId = groupId,
                        name = doc.getString(FIELD_MEMBER_NAME).orEmpty(),
                        email = doc.getString(FIELD_MEMBER_EMAIL)?.takeIf { it.isNotBlank() },
                        phone = doc.getString(FIELD_MEMBER_PHONE)?.takeIf { it.isNotBlank() },
                        familyId = doc.getString(FIELD_MEMBER_FAMILY_ID)?.takeIf { it.isNotBlank() },
                        family = doc.getString(FIELD_MEMBER_FAMILY)?.takeIf { it.isNotBlank() },
                        splitRatio = (doc.getDouble(FIELD_MEMBER_SPLIT_RATIO) ?: 1.0).takeIf { it > 0.0 } ?: 1.0,
                        includeInFamilySplit = doc.getBoolean(FIELD_MEMBER_INCLUDE_IN_FAMILY_SPLIT) ?: true,
                        hasOwnerNickname = doc.getBoolean(FIELD_MEMBER_HAS_OWNER_NICKNAME) ?: false,
                        contribution = contributionsByMember[doc.id] ?: 0.0,
                        userUid = doc.getString(FIELD_MEMBER_USER_UID),
                        createdAtMillis = doc.getTimestamp(FIELD_MEMBER_CREATED_AT)?.toDate()?.time ?: 0L
                    )
                }.sortedWith(
                    compareBy<GroupMember> { it.createdAtMillis }
                        .thenBy { it.name.lowercase(Locale.ROOT) }
                        .thenBy { it.id }
                )

                val group = groupDoc.toExpenseGroup(expenses.size, 0.0)
                val profileUidsToFetch = members
                    .filter { !it.hasOwnerNickname && !it.userUid.isNullOrBlank() }
                    .mapNotNull { it.userUid }
                    .distinct()

                if (profileUidsToFetch.isEmpty()) {
                    onComplete(
                        Result.success(
                            GroupDetails(
                                group = group,
                                members = members,
                                expenses = expenses,
                                families = families
                            )
                        )
                    )
                } else {
                    val profileTasks = profileUidsToFetch.map { uid ->
                        db.collection(COLLECTION_USERS).document(uid).get()
                    }
                    Tasks.whenAllComplete(profileTasks)
                        .addOnSuccessListener {
                            val profileNamesByUid = mutableMapOf<String, String>()
                            profileUidsToFetch.forEachIndexed { idx, uid ->
                                val snap = profileTasks[idx].takeIf { it.isSuccessful }?.result
                                val name = snap?.getString(FIELD_USER_DISPLAY_NAME)?.trim()?.takeIf { it.isNotBlank() }
                                if (name != null) profileNamesByUid[uid] = name
                            }
                            val resolvedMembers = members.map { member ->
                                if (!member.hasOwnerNickname && !member.userUid.isNullOrBlank()) {
                                    val profileName = profileNamesByUid[member.userUid]
                                    if (profileName != null) member.copy(name = profileName) else member
                                } else {
                                    member
                                }
                            }
                            onComplete(
                                Result.success(
                                    GroupDetails(
                                        group = group,
                                        members = resolvedMembers,
                                        expenses = expenses,
                                        families = families
                                    )
                                )
                            )
                        }
                        .addOnFailureListener {
                            onComplete(
                                Result.success(
                                    GroupDetails(
                                        group = group,
                                        members = members,
                                        expenses = expenses,
                                        families = families
                                    )
                                )
                            )
                        }
                }
            }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun deleteGroup(groupId: String, onComplete: (Result<Unit>) -> Unit) {
        val groupRef = db.collection(COLLECTION_GROUPS).document(groupId)
        val groupTask = groupRef.get()
        val expensesTask = groupRef.collection(COLLECTION_EXPENSES).get()
        val membersTask = groupRef.collection(COLLECTION_MEMBERS).get()
        val familiesTask = groupRef.collection(COLLECTION_FAMILIES).get()

        Tasks.whenAllComplete(groupTask, expensesTask, membersTask, familiesTask)
            .addOnSuccessListener {
                if (!groupTask.isSuccessful) {
                    onComplete(Result.failure(groupTask.exception ?: IllegalStateException("Couldn't load group.")))
                    return@addOnSuccessListener
                }
                val ownerUid = groupTask.result?.getString(FIELD_GROUP_OWNER_UID).orEmpty()
                val expenseRefs = expensesTask.takeIf { it.isSuccessful }?.result?.documents?.map { it.reference }.orEmpty()
                val familyRefs = familiesTask.takeIf { it.isSuccessful }?.result?.documents?.map { it.reference }.orEmpty()
                val memberDocs = membersTask.takeIf { it.isSuccessful }?.result?.documents.orEmpty()
                val protectedIds = setOf(ownerUid, LEGACY_OWNER_MEMBER_ID)
                val finalMemberRefs = memberDocs.filter { it.id in protectedIds }.map { it.reference }
                val otherMemberRefs = memberDocs.filter { it.id !in protectedIds }.map { it.reference }

                val preRefs = expenseRefs + familyRefs + otherMemberRefs
                deleteRefsInChunks(preRefs) { preResult ->
                    if (preResult.isFailure) {
                        onComplete(preResult)
                        return@deleteRefsInChunks
                    }
                    val finalBatch = db.batch()
                    finalMemberRefs.forEach { finalBatch.delete(it) }
                    finalBatch.delete(groupRef)
                    finalBatch.commit()
                        .addOnSuccessListener { onComplete(Result.success(Unit)) }
                        .addOnFailureListener { error -> onComplete(Result.failure(error)) }
                }
            }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun updateGroupName(
        groupId: String,
        newName: String,
        onComplete: (Result<Unit>) -> Unit
    ) {
        val trimmed = newName.trim()
        db.collection(COLLECTION_GROUPS)
            .document(groupId)
            .update(FIELD_GROUP_NAME, trimmed)
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun updateActivityViewers(
        groupId: String,
        viewerEmails: List<String>,
        onComplete: (Result<Unit>) -> Unit
    ) {
        val cleaned = viewerEmails
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(100)
        db.collection(COLLECTION_GROUPS)
            .document(groupId)
            .update(FIELD_GROUP_ACTIVITY_VIEWER_EMAILS, cleaned)
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun addFamily(
        groupId: String,
        name: String,
        onComplete: (Result<String>) -> Unit
    ) {
        val trimmed = name.trim()
        val familyRef = db.collection(COLLECTION_GROUPS)
            .document(groupId)
            .collection(COLLECTION_FAMILIES)
            .document()
        familyRef.set(
            mapOf(
                FIELD_FAMILY_NAME to trimmed,
                FIELD_FAMILY_NAME_LOWER to trimmed.lowercase(Locale.ROOT),
                FIELD_FAMILY_CREATED_AT to FieldValue.serverTimestamp()
            )
        )
            .addOnSuccessListener { onComplete(Result.success(familyRef.id)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun updateFamily(
        groupId: String,
        family: GroupFamily,
        newName: String,
        affectedMembers: List<GroupMember> = emptyList(),
        onComplete: (Result<Unit>) -> Unit
    ) {
        val trimmed = newName.trim()
        val groupRef = db.collection(COLLECTION_GROUPS).document(groupId)
        val batch = db.batch()
        batch.update(
            groupRef.collection(COLLECTION_FAMILIES).document(family.id),
            mapOf(
                FIELD_FAMILY_NAME to trimmed,
                FIELD_FAMILY_NAME_LOWER to trimmed.lowercase(Locale.ROOT)
            )
        )
        if (!trimmed.equals(family.name, ignoreCase = false)) {
            affectedMembers.forEach { member ->
                batch.update(
                    groupRef.collection(COLLECTION_MEMBERS).document(member.id),
                    FIELD_MEMBER_FAMILY,
                    trimmed
                )
            }
        }
        batch.commit()
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun createFamilyAndAssignMembers(
        groupId: String,
        name: String,
        affectedMembers: List<GroupMember>,
        onComplete: (Result<String>) -> Unit
    ) {
        val trimmed = name.trim()
        val groupRef = db.collection(COLLECTION_GROUPS).document(groupId)
        val familyRef = groupRef.collection(COLLECTION_FAMILIES).document()
        val batch = db.batch()
        batch.set(
            familyRef,
            mapOf(
                FIELD_FAMILY_NAME to trimmed,
                FIELD_FAMILY_NAME_LOWER to trimmed.lowercase(Locale.ROOT),
                FIELD_FAMILY_CREATED_AT to FieldValue.serverTimestamp()
            )
        )
        affectedMembers.forEach { member ->
            batch.update(
                groupRef.collection(COLLECTION_MEMBERS).document(member.id),
                mapOf(
                    FIELD_MEMBER_FAMILY_ID to familyRef.id,
                    FIELD_MEMBER_FAMILY to trimmed,
                    FIELD_MEMBER_SPLIT_RATIO to 1.0
                )
            )
        }
        batch.commit()
            .addOnSuccessListener { onComplete(Result.success(familyRef.id)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun deleteFamily(
        groupId: String,
        familyId: String,
        onComplete: (Result<Unit>) -> Unit
    ) {
        db.collection(COLLECTION_GROUPS)
            .document(groupId)
            .collection(COLLECTION_FAMILIES)
            .document(familyId)
            .delete()
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun addMember(
        groupId: String,
        fullName: String,
        email: String? = null,
        phone: String? = null,
        invitedUid: String? = null,
        familyId: String? = null,
        family: String? = null,
        splitRatio: Double = 1.0,
        includeInFamilySplit: Boolean = true,
        onComplete: (Result<Unit>) -> Unit
    ) {
        val normalizedEmail = email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val trimmedPhone = phone?.trim()?.takeIf { it.isNotBlank() }
        val trimmedFamilyId = familyId?.trim()?.takeIf { it.isNotBlank() }
        val trimmedFamily = family?.trim()?.takeIf { it.isNotBlank() }
        val safeRatio = if (splitRatio > 0.0) splitRatio else 1.0
        val trimmedName = fullName.trim()
        val nameLower = trimmedName.lowercase(Locale.ROOT)
        val resolvedUid = invitedUid?.trim()?.takeIf { it.isNotBlank() }
        val groupRef = db.collection(COLLECTION_GROUPS).document(groupId)
        val groupTask = groupRef.get()
        val membersTask = groupRef.collection(COLLECTION_MEMBERS).get()

        Tasks.whenAllComplete(groupTask, membersTask)
            .addOnSuccessListener {
                if (!groupTask.isSuccessful) {
                    onComplete(Result.failure(groupTask.exception ?: IllegalStateException("Couldn't verify group.")))
                    return@addOnSuccessListener
                }
                if (!membersTask.isSuccessful) {
                    onComplete(Result.failure(membersTask.exception ?: IllegalStateException("Couldn't verify members.")))
                    return@addOnSuccessListener
                }

                val existingEmailsOnGroup = (groupTask.result?.get(FIELD_GROUP_MEMBER_EMAILS) as? List<*>)
                    ?.filterIsInstance<String>()
                    ?.map { it.trim().lowercase(Locale.ROOT) }
                    ?.toSet()
                    .orEmpty()
                val existingMembers = membersTask.result?.documents.orEmpty()
                if (resolvedUid != null && existingMembers.any { it.id == resolvedUid || it.getString(FIELD_MEMBER_USER_UID) == resolvedUid }) {
                    onComplete(Result.failure(DuplicateMemberException("This user is already in the group.")))
                    return@addOnSuccessListener
                }
                if (normalizedEmail != null) {
                    val matchingEmailMember = existingMembers.firstOrNull {
                        it.getString(FIELD_MEMBER_EMAIL)?.trim()?.lowercase(Locale.ROOT) == normalizedEmail
                    }
                    if (matchingEmailMember != null) {
                        onComplete(Result.failure(DuplicateMemberException("This email is already in the group.")))
                        return@addOnSuccessListener
                    }
                    if (normalizedEmail in existingEmailsOnGroup) {
                        onComplete(Result.failure(DuplicateMemberException("This email is already in the group.")))
                        return@addOnSuccessListener
                    }
                }
                if (trimmedPhone != null) {
                    val matchingPhoneMember = existingMembers.firstOrNull {
                        it.getString(FIELD_MEMBER_PHONE)?.trim() == trimmedPhone
                    }
                    if (matchingPhoneMember != null) {
                        onComplete(Result.failure(DuplicateMemberException("This phone number is already in the group.")))
                        return@addOnSuccessListener
                    }
                }
                val matchingNameMember = existingMembers.firstOrNull {
                    it.getString(FIELD_MEMBER_NAME_LOWER) == nameLower ||
                        it.getString(FIELD_MEMBER_NAME)?.trim()?.lowercase(Locale.ROOT) == nameLower
                }
                if (matchingNameMember != null) {
                    onComplete(Result.failure(DuplicateMemberException("That name is already in this group.")))
                    return@addOnSuccessListener
                }

                val membersRef = groupRef.collection(COLLECTION_MEMBERS)
                val memberRef = if (resolvedUid != null) membersRef.document(resolvedUid) else membersRef.document()
                val batch = db.batch()
                batch.set(
                    memberRef,
                    mapOf(
                        FIELD_MEMBER_NAME to trimmedName,
                        FIELD_MEMBER_NAME_LOWER to nameLower,
                        FIELD_MEMBER_EMAIL to normalizedEmail,
                        FIELD_MEMBER_PHONE to trimmedPhone,
                        FIELD_MEMBER_FAMILY_ID to trimmedFamilyId,
                        FIELD_MEMBER_FAMILY to trimmedFamily,
                        FIELD_MEMBER_SPLIT_RATIO to safeRatio,
                        FIELD_MEMBER_INCLUDE_IN_FAMILY_SPLIT to includeInFamilySplit,
                        FIELD_MEMBER_USER_UID to resolvedUid,
                        FIELD_MEMBER_ACTIVE to true,
                        FIELD_MEMBER_CREATED_AT to FieldValue.serverTimestamp()
                    )
                )
                val newMemberCount = (membersTask.result?.size() ?: 0) + 1
                val ownerEmailSnapshot = FirebaseAuth.getInstance().currentUser?.email
                    ?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
                val groupUpdates = mutableMapOf<String, Any>(
                    FIELD_GROUP_MEMBER_COUNT to newMemberCount
                )
                if (ownerEmailSnapshot != null &&
                    groupTask.result?.getString(FIELD_GROUP_OWNER_EMAIL).isNullOrBlank() &&
                    groupTask.result?.getString(FIELD_GROUP_OWNER_UID) == FirebaseAuth.getInstance().currentUser?.uid
                ) {
                    groupUpdates[FIELD_GROUP_OWNER_EMAIL] = ownerEmailSnapshot
                }
                if (normalizedEmail != null) {
                    groupUpdates[FIELD_GROUP_PENDING_INVITE_EMAILS] = FieldValue.arrayUnion(normalizedEmail)
                    groupUpdates[FIELD_GROUP_DECLINED_INVITE_EMAILS] = FieldValue.arrayRemove(normalizedEmail)
                }
                batch.update(groupRef, groupUpdates)
                val groupNameForPush = groupTask.result?.getString(FIELD_GROUP_NAME).orEmpty().ifBlank { "Group" }
                val ownerEmailForPush = ownerEmailSnapshot ?: groupTask.result?.getString(FIELD_GROUP_OWNER_EMAIL).orEmpty().ifBlank { "Someone" }
                batch.commit()
                    .addOnSuccessListener {
                        if (normalizedEmail != null) {
                            PushNotificationManager.sendBackgroundPush(
                                context = appContext,
                                recipientEmails = listOf(normalizedEmail),
                                type = "invite",
                                title = "Group invitation",
                                body = "$ownerEmailForPush invited you to join $groupNameForPush",
                                groupId = groupId,
                                groupName = groupNameForPush
                            )
                        }
                        onComplete(Result.success(Unit))
                    }
                    .addOnFailureListener { error -> onComplete(Result.failure(error)) }
            }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    class DuplicateMemberException(message: String) : IllegalStateException(message)

    fun updateMember(
        groupId: String,
        member: GroupMember,
        newName: String,
        newEmail: String?,
        newPhone: String?,
        newFamilyId: String? = member.familyId,
        newFamily: String? = member.family,
        newSplitRatio: Double = member.splitRatio,
        newIncludeInFamilySplit: Boolean = member.includeInFamilySplit,
        onComplete: (Result<Unit>) -> Unit
    ) {
        val trimmedName = newName.trim()
        val oldNormalizedEmail = member.email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val normalizedEmail = newEmail?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val trimmedPhone = newPhone?.trim()?.takeIf { it.isNotBlank() }
        val trimmedFamilyId = newFamilyId?.trim()?.takeIf { it.isNotBlank() }
        val trimmedFamily = newFamily?.trim()?.takeIf { it.isNotBlank() }
        val safeRatio = if (newSplitRatio > 0.0) newSplitRatio else 1.0
        val groupRef = db.collection(COLLECTION_GROUPS).document(groupId)
        val memberRef = groupRef.collection(COLLECTION_MEMBERS).document(member.id)
        val nameChanged = trimmedName != member.name.trim()
        val hasOwnerNickname = member.hasOwnerNickname || nameChanged
        val batch = db.batch()
        batch.update(
            memberRef,
            mapOf(
                FIELD_MEMBER_NAME to trimmedName,
                FIELD_MEMBER_NAME_LOWER to trimmedName.lowercase(Locale.ROOT),
                FIELD_MEMBER_EMAIL to normalizedEmail,
                FIELD_MEMBER_PHONE to trimmedPhone,
                FIELD_MEMBER_FAMILY_ID to trimmedFamilyId,
                FIELD_MEMBER_FAMILY to trimmedFamily,
                FIELD_MEMBER_SPLIT_RATIO to safeRatio,
                FIELD_MEMBER_INCLUDE_IN_FAMILY_SPLIT to newIncludeInFamilySplit,
                FIELD_MEMBER_HAS_OWNER_NICKNAME to hasOwnerNickname,
                FIELD_MEMBER_ACTIVE to true
            )
        )
        if (oldNormalizedEmail != null && oldNormalizedEmail != normalizedEmail) {
            batch.update(groupRef, FIELD_GROUP_MEMBER_EMAILS, FieldValue.arrayRemove(oldNormalizedEmail))
            batch.update(groupRef, FIELD_GROUP_PENDING_INVITE_EMAILS, FieldValue.arrayRemove(oldNormalizedEmail))
            batch.update(groupRef, FIELD_GROUP_DECLINED_INVITE_EMAILS, FieldValue.arrayRemove(oldNormalizedEmail))
        }
        if (normalizedEmail != null && oldNormalizedEmail != normalizedEmail) {
            batch.update(groupRef, FIELD_GROUP_PENDING_INVITE_EMAILS, FieldValue.arrayUnion(normalizedEmail))
            batch.update(groupRef, FIELD_GROUP_DECLINED_INVITE_EMAILS, FieldValue.arrayRemove(normalizedEmail))
        }
        batch.commit()
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }


    fun deleteMemberPermanently(
        groupId: String,
        member: GroupMember,
        onComplete: (Result<Unit>) -> Unit
    ) {
        val groupRef = db.collection(COLLECTION_GROUPS).document(groupId)
        val memberRef = groupRef.collection(COLLECTION_MEMBERS).document(member.id)
        val batch = db.batch()
        batch.delete(memberRef)
        val normalizedEmail = member.email?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val deleteGroupUpdates = mutableMapOf<String, Any>(
            FIELD_GROUP_MEMBER_COUNT to FieldValue.increment(-1)
        )
        if (normalizedEmail.isNotBlank()) {
            deleteGroupUpdates[FIELD_GROUP_MEMBER_EMAILS] = FieldValue.arrayRemove(normalizedEmail)
            deleteGroupUpdates[FIELD_GROUP_PENDING_INVITE_EMAILS] = FieldValue.arrayRemove(normalizedEmail)
            deleteGroupUpdates[FIELD_GROUP_DECLINED_INVITE_EMAILS] = FieldValue.arrayRemove(normalizedEmail)
            deleteGroupUpdates[FIELD_GROUP_ACTIVITY_VIEWER_EMAILS] = FieldValue.arrayRemove(normalizedEmail)
        }
        batch.update(groupRef, deleteGroupUpdates)
        batch.commit()
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }


    fun getPendingInvitations(
        userEmail: String?,
        onComplete: (Result<List<ExpenseGroup>>) -> Unit
    ) {
        val normalizedEmail = userEmail?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        if (normalizedEmail == null) {
            onComplete(Result.success(emptyList()))
            return
        }
        db.collection(COLLECTION_GROUPS)
            .whereArrayContains(FIELD_GROUP_PENDING_INVITE_EMAILS, normalizedEmail)
            .get()
            .addOnSuccessListener { snapshot ->
                val invites = snapshot.documents
                    .map { doc -> doc.toExpenseGroup(expenseCount = 0, monthlyTotal = 0.0) }
                    .filter { !it.isPersonal }
                    .sortedByDescending { it.createdAtMillis }
                onComplete(Result.success(invites))
            }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun acceptInvitation(
        groupId: String,
        userEmail: String,
        onComplete: (Result<Unit>) -> Unit
    ) {
        val normalizedEmail = userEmail.trim().lowercase(Locale.ROOT)
        if (groupId.isBlank() || normalizedEmail.isBlank()) {
            onComplete(Result.failure(IllegalArgumentException("Missing group or email.")))
            return
        }
        db.collection(COLLECTION_GROUPS).document(groupId)
            .update(
                mapOf(
                    FIELD_GROUP_PENDING_INVITE_EMAILS to FieldValue.arrayRemove(normalizedEmail),
                    FIELD_GROUP_MEMBER_EMAILS to FieldValue.arrayUnion(normalizedEmail),
                    FIELD_GROUP_DECLINED_INVITE_EMAILS to FieldValue.arrayRemove(normalizedEmail)
                )
            )
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    /**
     * Disconnects the currently signed-in non-owner member from a shared group
     * by removing their email from [FIELD_GROUP_MEMBER_EMAILS] and
     * [FIELD_GROUP_ACTIVITY_VIEWER_EMAILS] while preserving historical expenses.
     */
    fun disconnectFromGroup(
        groupId: String,
        userEmail: String,
        onComplete: (Result<Unit>) -> Unit
    ) {
        val normalizedEmail = userEmail.trim().lowercase(Locale.ROOT)
        if (groupId.isBlank() || normalizedEmail.isBlank()) {
            onComplete(Result.failure(IllegalArgumentException("Missing group or email.")))
            return
        }
        db.collection(COLLECTION_GROUPS).document(groupId)
            .update(
                mapOf(
                    FIELD_GROUP_MEMBER_EMAILS to FieldValue.arrayRemove(normalizedEmail),
                    FIELD_GROUP_ACTIVITY_VIEWER_EMAILS to FieldValue.arrayRemove(normalizedEmail)
                )
            )
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun declineInvitation(
        groupId: String,
        userEmail: String,
        onComplete: (Result<Unit>) -> Unit
    ) {
        val normalizedEmail = userEmail.trim().lowercase(Locale.ROOT)
        if (groupId.isBlank() || normalizedEmail.isBlank()) {
            onComplete(Result.failure(IllegalArgumentException("Missing group or email.")))
            return
        }
        db.collection(COLLECTION_GROUPS).document(groupId)
            .update(
                mapOf(
                    FIELD_GROUP_PENDING_INVITE_EMAILS to FieldValue.arrayRemove(normalizedEmail),
                    FIELD_GROUP_DECLINED_INVITE_EMAILS to FieldValue.arrayUnion(normalizedEmail)
                )
            )
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun resendInvitation(
        groupId: String,
        userEmail: String,
        ownerEmail: String? = null,
        memberCount: Int? = null,
        onComplete: (Result<Unit>) -> Unit
    ) {
        val normalizedEmail = userEmail.trim().lowercase(Locale.ROOT)
        if (groupId.isBlank() || normalizedEmail.isBlank()) {
            onComplete(Result.failure(IllegalArgumentException("Missing group or email.")))
            return
        }
        val updates = mutableMapOf<String, Any>(
            FIELD_GROUP_DECLINED_INVITE_EMAILS to FieldValue.arrayRemove(normalizedEmail),
            FIELD_GROUP_PENDING_INVITE_EMAILS to FieldValue.arrayUnion(normalizedEmail)
        )
        ownerEmail?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }?.let {
            updates[FIELD_GROUP_OWNER_EMAIL] = it
        }
        if (memberCount != null && memberCount >= 0) {
            updates[FIELD_GROUP_MEMBER_COUNT] = memberCount
        }
        db.collection(COLLECTION_GROUPS).document(groupId)
            .update(updates)
            .addOnSuccessListener {
                val inviterLabel = ownerEmail?.trim()?.takeIf { it.isNotBlank() } ?: "Someone"
                PushNotificationManager.sendBackgroundPush(
                    context = appContext,
                    recipientEmails = listOf(normalizedEmail),
                    type = "invite",
                    title = "Group invitation",
                    body = "$inviterLabel invited you to join a group",
                    groupId = groupId
                )
                onComplete(Result.success(Unit))
            }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun syncGroupInviteMetadata(
        groupId: String,
        ownerEmail: String?,
        memberCount: Int
    ) {
        if (groupId.isBlank() || memberCount < 0) return
        val updates = mutableMapOf<String, Any>(
            FIELD_GROUP_MEMBER_COUNT to memberCount
        )
        ownerEmail?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }?.let {
            updates[FIELD_GROUP_OWNER_EMAIL] = it
        }
        db.collection(COLLECTION_GROUPS).document(groupId).update(updates)
    }

    fun getNotifications(
        uid: String,
        onComplete: (Result<List<AppNotification>>) -> Unit
    ) {
        if (uid.isBlank()) {
            onComplete(Result.success(emptyList()))
            return
        }
        db.collection(COLLECTION_USERS)
            .document(uid)
            .collection(COLLECTION_NOTIFICATIONS)
            .orderBy(FIELD_NOTIF_CREATED_AT, com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(50)
            .get()
            .addOnSuccessListener { snap ->
                val list = snap.documents.map { doc ->
                    AppNotification(
                        id = doc.id,
                        type = doc.getString(FIELD_NOTIF_TYPE).orEmpty(),
                        title = doc.getString(FIELD_NOTIF_TITLE).orEmpty(),
                        body = doc.getString(FIELD_NOTIF_BODY).orEmpty(),
                        groupId = doc.getString(FIELD_NOTIF_GROUP_ID).orEmpty(),
                        groupName = doc.getString(FIELD_NOTIF_GROUP_NAME).orEmpty(),
                        expenseId = doc.getString(FIELD_NOTIF_EXPENSE_ID).orEmpty(),
                        splitId = doc.getString(FIELD_NOTIF_SPLIT_ID).orEmpty(),
                        isRead = doc.getBoolean(FIELD_NOTIF_IS_READ) ?: false,
                        createdAtMillis = doc.getTimestamp(FIELD_NOTIF_CREATED_AT)?.toDate()?.time ?: 0L
                    )
                }
                onComplete(Result.success(list))
            }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun markNotificationRead(uid: String, notifId: String) {
        if (uid.isBlank() || notifId.isBlank()) return
        db.collection(COLLECTION_USERS)
            .document(uid)
            .collection(COLLECTION_NOTIFICATIONS)
            .document(notifId)
            .update(FIELD_NOTIF_IS_READ, true)
    }

    fun markAllNotificationsRead(
        uid: String,
        notifIds: List<String>,
        onComplete: (Result<Unit>) -> Unit
    ) {
        if (uid.isBlank() || notifIds.isEmpty()) {
            onComplete(Result.success(Unit))
            return
        }
        val batch = db.batch()
        val col = db.collection(COLLECTION_USERS).document(uid).collection(COLLECTION_NOTIFICATIONS)
        notifIds.take(MAX_BATCH_SIZE).forEach { id ->
            batch.update(col.document(id), FIELD_NOTIF_IS_READ, true)
        }
        batch.commit()
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { err -> onComplete(Result.failure(err)) }
    }

    fun clearAllNotifications(
        uid: String,
        notifIds: List<String>,
        onComplete: (Result<Unit>) -> Unit
    ) {
        if (uid.isBlank() || notifIds.isEmpty()) {
            onComplete(Result.success(Unit))
            return
        }
        val batch = db.batch()
        val col = db.collection(COLLECTION_USERS).document(uid).collection(COLLECTION_NOTIFICATIONS)
        notifIds.take(MAX_BATCH_SIZE).forEach { id ->
            batch.delete(col.document(id))
        }
        batch.commit()
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { err -> onComplete(Result.failure(err)) }
    }

    fun sendInAppNotification(
        recipientUids: Collection<String>,
        type: String,
        title: String,
        body: String,
        groupId: String = "",
        groupName: String = "",
        expenseId: String = "",
        splitId: String = ""
    ) {
        val actorUid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val targets = recipientUids
            .map { it.trim() }
            .filter { it.isNotBlank() && it != actorUid }
            .distinct()
        if (targets.isEmpty()) return
        val payload = mapOf(
            FIELD_NOTIF_TYPE to type.take(40),
            FIELD_NOTIF_TITLE to title.take(120),
            FIELD_NOTIF_BODY to body.take(300),
            FIELD_NOTIF_GROUP_ID to groupId.take(128),
            FIELD_NOTIF_GROUP_NAME to groupName.take(120),
            FIELD_NOTIF_EXPENSE_ID to expenseId.take(128),
            FIELD_NOTIF_SPLIT_ID to splitId.take(128),
            FIELD_NOTIF_CREATED_BY_UID to actorUid,
            FIELD_NOTIF_IS_READ to false,
            FIELD_NOTIF_CREATED_AT to FieldValue.serverTimestamp()
        )
        targets.forEach { uid ->
            db.collection(COLLECTION_USERS)
                .document(uid)
                .collection(COLLECTION_NOTIFICATIONS)
                .document()
                .set(payload)
        }
        PushNotificationManager.sendBackgroundPush(
            context = appContext,
            recipientUids = targets,
            type = type,
            title = title,
            body = body,
            groupId = groupId,
            groupName = groupName,
            expenseId = expenseId,
            splitId = splitId
        )
    }

    data class SplitContribution(
        val memberId: String,
        val userUid: String?,
        val amount: Double
    )

    fun addSplitExpenses(
        groupId: String,
        contributions: List<SplitContribution>,
        category: String,
        note: String,
        date: String,
        subcategory: String? = null,
        paymentMethod: String? = null,
        onComplete: (Result<Unit>) -> Unit
    ) {
        val validContributions = contributions.filter { it.amount > 0.0 }
        if (validContributions.isEmpty()) {
            onComplete(Result.failure(IllegalArgumentException("Enter at least one contribution greater than zero.")))
            return
        }
        val expensesRef = db.collection(COLLECTION_GROUPS)
            .document(groupId)
            .collection(COLLECTION_EXPENSES)
        val splitId = expensesRef.document().id
        val actor = currentActor()
        val cleanPaymentMethod = paymentMethod?.trim()?.take(40)?.takeIf { it.isNotBlank() }
        val batch = db.batch()
        validContributions.forEach { contribution ->
            batch.set(
                expensesRef.document(),
                mapOf(
                    FIELD_EXPENSE_PAID_BY_MEMBER_ID to contribution.memberId,
                    FIELD_EXPENSE_PAID_BY_USER_UID to contribution.userUid,
                    FIELD_EXPENSE_AMOUNT to contribution.amount,
                    FIELD_EXPENSE_CATEGORY to category,
                    FIELD_EXPENSE_SUBCATEGORY to subcategory,
                    FIELD_EXPENSE_PAYMENT_METHOD to cleanPaymentMethod,
                    FIELD_EXPENSE_NOTE to note,
                    FIELD_EXPENSE_DATE to date,
                    FIELD_EXPENSE_SPLIT_ID to splitId,
                    FIELD_EXPENSE_TYPE to EXPENSE_TYPE_SHARED,
                    FIELD_EXPENSE_SPLIT_SHARES to null,
                    FIELD_EXPENSE_SPLIT_PAYERS to null,
                    FIELD_EXPENSE_CREATED_BY_UID to actor.uid,
                    FIELD_EXPENSE_CREATED_BY_NAME to actor.name,
                    FIELD_EXPENSE_UPDATED_BY_UID to actor.uid,
                    FIELD_EXPENSE_UPDATED_BY_NAME to actor.name,
                    FIELD_EXPENSE_EDIT_COUNT to 0,
                    FIELD_EXPENSE_CREATED_AT to FieldValue.serverTimestamp(),
                    FIELD_EXPENSE_UPDATED_AT to FieldValue.serverTimestamp()
                )
            )
        }
        batch.commit()
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }


    fun updateSplitExpenses(
        groupId: String,
        splitId: String,
        existingExpenses: List<Expense>,
        contributions: List<SplitContribution>,
        category: String,
        note: String,
        date: String,
        subcategory: String? = null,
        paymentMethod: String? = null,
        editChanges: List<String> = emptyList(),
        onComplete: (Result<Unit>) -> Unit
    ) {
        val validContributions = contributions.filter { it.amount > 0.0 }
        if (validContributions.isEmpty()) {
            onComplete(Result.failure(IllegalArgumentException("Enter at least one contribution greater than zero.")))
            return
        }
        val expensesRef = db.collection(COLLECTION_GROUPS)
            .document(groupId)
            .collection(COLLECTION_EXPENSES)
        val remainingByMember = existingExpenses
            .groupBy { it.paidByMemberId }
            .mapValues { it.value.toMutableList() }
            .toMutableMap()
        val actor = currentActor()
        val nowMillis = System.currentTimeMillis()
        val historySource = existingExpenses.maxByOrNull { it.updatedAtMillis }
        val mergedHistory = if (editChanges.isNotEmpty()) {
            sanitizeEditChanges(
                ExpenseRowUi.mergeEditHistory(
                    existing = historySource,
                    newChanges = editChanges,
                    actorUid = actor.uid,
                    actorName = actor.name,
                    timestampMillis = nowMillis
                )
            )
        } else {
            emptyList()
        }
        val cleanPaymentMethod = paymentMethod?.trim()?.take(40)?.takeIf { it.isNotBlank() }
        val batch = db.batch()

        validContributions.forEach { contribution ->
            val existingList = remainingByMember[contribution.memberId]
            val existingDoc = if (!existingList.isNullOrEmpty()) existingList.removeAt(0) else null
            if (existingDoc != null) {
                val updateData = mutableMapOf<String, Any?>(
                    FIELD_EXPENSE_PAID_BY_MEMBER_ID to contribution.memberId,
                    FIELD_EXPENSE_PAID_BY_USER_UID to contribution.userUid,
                    FIELD_EXPENSE_AMOUNT to contribution.amount,
                    FIELD_EXPENSE_CATEGORY to category,
                    FIELD_EXPENSE_SUBCATEGORY to subcategory,
                    FIELD_EXPENSE_PAYMENT_METHOD to cleanPaymentMethod,
                    FIELD_EXPENSE_NOTE to note,
                    FIELD_EXPENSE_DATE to date,
                    FIELD_EXPENSE_SPLIT_ID to splitId,
                    FIELD_EXPENSE_TYPE to EXPENSE_TYPE_SHARED,
                    FIELD_EXPENSE_SPLIT_SHARES to null,
                    FIELD_EXPENSE_SPLIT_PAYERS to null,
                    FIELD_EXPENSE_UPDATED_BY_UID to actor.uid,
                    FIELD_EXPENSE_UPDATED_BY_NAME to actor.name,
                    FIELD_EXPENSE_EDIT_COUNT to (existingDoc.editCount + 1),
                    FIELD_EXPENSE_UPDATED_AT to FieldValue.serverTimestamp()
                )
                if (mergedHistory.isNotEmpty()) {
                    updateData[FIELD_EXPENSE_LAST_EDIT_CHANGES] = mergedHistory
                }
                batch.update(expensesRef.document(existingDoc.id), updateData)
            } else {
                val newData = mutableMapOf<String, Any?>(
                    FIELD_EXPENSE_PAID_BY_MEMBER_ID to contribution.memberId,
                    FIELD_EXPENSE_PAID_BY_USER_UID to contribution.userUid,
                    FIELD_EXPENSE_AMOUNT to contribution.amount,
                    FIELD_EXPENSE_CATEGORY to category,
                    FIELD_EXPENSE_SUBCATEGORY to subcategory,
                    FIELD_EXPENSE_NOTE to note,
                    FIELD_EXPENSE_DATE to date,
                    FIELD_EXPENSE_SPLIT_ID to splitId,
                    FIELD_EXPENSE_TYPE to EXPENSE_TYPE_SHARED,
                    FIELD_EXPENSE_SPLIT_SHARES to null,
                    FIELD_EXPENSE_SPLIT_PAYERS to null,
                    FIELD_EXPENSE_CREATED_BY_UID to actor.uid,
                    FIELD_EXPENSE_CREATED_BY_NAME to actor.name,
                    FIELD_EXPENSE_UPDATED_BY_UID to actor.uid,
                    FIELD_EXPENSE_UPDATED_BY_NAME to actor.name,
                    FIELD_EXPENSE_EDIT_COUNT to 0,
                    FIELD_EXPENSE_CREATED_AT to FieldValue.serverTimestamp(),
                    FIELD_EXPENSE_UPDATED_AT to FieldValue.serverTimestamp()
                )
                if (mergedHistory.isNotEmpty()) {
                    newData[FIELD_EXPENSE_LAST_EDIT_CHANGES] = mergedHistory
                }
                batch.set(expensesRef.document(), newData)
            }
        }

        remainingByMember.values.flatten().forEach { obsolete ->
            batch.delete(expensesRef.document(obsolete.id))
        }

        batch.commit()
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun replaceSplitWithExpense(
        groupId: String,
        existingExpenses: List<Expense>,
        paidByMemberId: String,
        paidByUserUid: String?,
        amount: Double,
        category: String,
        note: String,
        date: String,
        subcategory: String? = null,
        expenseType: String = EXPENSE_TYPE_INDIVIDUAL,
        splitShares: List<SplitShare> = emptyList(),
        splitPayers: List<SplitShare> = emptyList(),
        paymentMethod: String? = null,
        editChanges: List<String> = emptyList(),
        onComplete: (Result<Unit>) -> Unit
    ) {
        val expensesRef = db.collection(COLLECTION_GROUPS)
            .document(groupId)
            .collection(COLLECTION_EXPENSES)
        val keeper = existingExpenses.firstOrNull { it.paidByMemberId == paidByMemberId }
            ?: existingExpenses.firstOrNull()
        val sharesPayload = splitShares.toFirestoreShares()
        val payersPayload = splitPayers.toFirestoreShares()
        val actor = currentActor()
        val nowMillis = System.currentTimeMillis()
        val historySource = existingExpenses.maxByOrNull { it.updatedAtMillis } ?: keeper
        val mergedHistory = if (editChanges.isNotEmpty()) {
            sanitizeEditChanges(
                ExpenseRowUi.mergeEditHistory(
                    existing = historySource,
                    newChanges = editChanges,
                    actorUid = actor.uid,
                    actorName = actor.name,
                    timestampMillis = nowMillis
                )
            )
        } else {
            emptyList()
        }
        val cleanPaymentMethod = paymentMethod?.trim()?.take(40)?.takeIf { it.isNotBlank() }
        val batch = db.batch()
        if (keeper != null) {
            val updateData = mutableMapOf<String, Any?>(
                FIELD_EXPENSE_PAID_BY_MEMBER_ID to paidByMemberId,
                FIELD_EXPENSE_PAID_BY_USER_UID to paidByUserUid,
                FIELD_EXPENSE_AMOUNT to amount,
                FIELD_EXPENSE_CATEGORY to category,
                FIELD_EXPENSE_SUBCATEGORY to subcategory,
                FIELD_EXPENSE_PAYMENT_METHOD to cleanPaymentMethod,
                FIELD_EXPENSE_NOTE to note,
                FIELD_EXPENSE_DATE to date,
                FIELD_EXPENSE_SPLIT_ID to null,
                FIELD_EXPENSE_TYPE to expenseType,
                FIELD_EXPENSE_SPLIT_SHARES to sharesPayload,
                FIELD_EXPENSE_SPLIT_PAYERS to payersPayload,
                FIELD_EXPENSE_UPDATED_BY_UID to actor.uid,
                FIELD_EXPENSE_UPDATED_BY_NAME to actor.name,
                FIELD_EXPENSE_EDIT_COUNT to (keeper.editCount + 1),
                FIELD_EXPENSE_UPDATED_AT to FieldValue.serverTimestamp()
            )
            if (mergedHistory.isNotEmpty()) {
                updateData[FIELD_EXPENSE_LAST_EDIT_CHANGES] = mergedHistory
            }
            batch.update(expensesRef.document(keeper.id), updateData)
            existingExpenses.filter { it.id != keeper.id }.forEach { obsolete ->
                batch.delete(expensesRef.document(obsolete.id))
            }
        } else {
            batch.set(
                expensesRef.document(),
                mapOf(
                    FIELD_EXPENSE_PAID_BY_MEMBER_ID to paidByMemberId,
                    FIELD_EXPENSE_PAID_BY_USER_UID to paidByUserUid,
                    FIELD_EXPENSE_AMOUNT to amount,
                    FIELD_EXPENSE_CATEGORY to category,
                    FIELD_EXPENSE_SUBCATEGORY to subcategory,
                    FIELD_EXPENSE_NOTE to note,
                    FIELD_EXPENSE_DATE to date,
                    FIELD_EXPENSE_SPLIT_ID to null,
                    FIELD_EXPENSE_TYPE to expenseType,
                    FIELD_EXPENSE_SPLIT_SHARES to sharesPayload,
                    FIELD_EXPENSE_SPLIT_PAYERS to payersPayload,
                    FIELD_EXPENSE_CREATED_BY_UID to actor.uid,
                    FIELD_EXPENSE_CREATED_BY_NAME to actor.name,
                    FIELD_EXPENSE_UPDATED_BY_UID to actor.uid,
                    FIELD_EXPENSE_UPDATED_BY_NAME to actor.name,
                    FIELD_EXPENSE_EDIT_COUNT to 0,
                    FIELD_EXPENSE_CREATED_AT to FieldValue.serverTimestamp(),
                    FIELD_EXPENSE_UPDATED_AT to FieldValue.serverTimestamp()
                )
            )
        }
        batch.commit()
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun addExpense(
        groupId: String,
        paidByMemberId: String,
        paidByUserUid: String?,
        amount: Double,
        category: String,
        note: String,
        date: String,
        subcategory: String? = null,
        expenseType: String = EXPENSE_TYPE_INDIVIDUAL,
        splitShares: List<SplitShare> = emptyList(),
        splitPayers: List<SplitShare> = emptyList(),
        isSettlement: Boolean = false,
        paymentMethod: String? = null,
        onComplete: (Result<String>) -> Unit
    ) {
        val expenseRef = db.collection(COLLECTION_GROUPS)
            .document(groupId)
            .collection(COLLECTION_EXPENSES)
            .document()
        val actor = currentActor()
        val cleanPaymentMethod = paymentMethod?.trim()?.take(40)?.takeIf { it.isNotBlank() }
        val payload = mutableMapOf<String, Any?>(
            FIELD_EXPENSE_PAID_BY_MEMBER_ID to paidByMemberId,
            FIELD_EXPENSE_PAID_BY_USER_UID to paidByUserUid,
            FIELD_EXPENSE_AMOUNT to amount,
            FIELD_EXPENSE_CATEGORY to category,
            FIELD_EXPENSE_SUBCATEGORY to subcategory,
            FIELD_EXPENSE_PAYMENT_METHOD to cleanPaymentMethod,
            FIELD_EXPENSE_NOTE to note,
            FIELD_EXPENSE_DATE to date,
            FIELD_EXPENSE_TYPE to expenseType,
            FIELD_EXPENSE_SPLIT_SHARES to splitShares.toFirestoreShares(),
            FIELD_EXPENSE_SPLIT_PAYERS to splitPayers.toFirestoreShares(),
            FIELD_EXPENSE_CREATED_BY_UID to actor.uid,
            FIELD_EXPENSE_CREATED_BY_NAME to actor.name,
            FIELD_EXPENSE_UPDATED_BY_UID to actor.uid,
            FIELD_EXPENSE_UPDATED_BY_NAME to actor.name,
            FIELD_EXPENSE_EDIT_COUNT to 0,
            FIELD_EXPENSE_CREATED_AT to FieldValue.serverTimestamp(),
            FIELD_EXPENSE_UPDATED_AT to FieldValue.serverTimestamp()
        )
        if (isSettlement) {
            payload[FIELD_EXPENSE_IS_SETTLEMENT] = true
        }
        expenseRef.set(payload)
            .addOnSuccessListener {
                notifyGroupMembersExpenseEvent(
                    groupId = groupId,
                    action = "added",
                    isSettlement = isSettlement,
                    category = category,
                    amount = amount,
                    expenseId = expenseRef.id,
                    splitId = ""
                )
                onComplete(Result.success(expenseRef.id))
            }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    fun updateExpense(
        expense: Expense,
        editChanges: List<String> = emptyList(),
        onComplete: (Result<Unit>) -> Unit
    ) {
        val typeToSave = expense.resolvedType
        val actor = currentActor()
        val nowMillis = System.currentTimeMillis()
        val mergedHistory = if (editChanges.isNotEmpty()) {
            sanitizeEditChanges(
                ExpenseRowUi.mergeEditHistory(
                    existing = expense,
                    newChanges = editChanges,
                    actorUid = actor.uid,
                    actorName = actor.name,
                    timestampMillis = nowMillis
                )
            )
        } else {
            emptyList()
        }
        val cleanPaymentMethod = expense.paymentMethod?.trim()?.take(40)?.takeIf { it.isNotBlank() }
        val updateData = mutableMapOf<String, Any?>(
            FIELD_EXPENSE_PAID_BY_MEMBER_ID to expense.paidByMemberId,
            FIELD_EXPENSE_PAID_BY_USER_UID to expense.paidByUserUid,
            FIELD_EXPENSE_AMOUNT to expense.amount,
            FIELD_EXPENSE_CATEGORY to expense.category,
            FIELD_EXPENSE_SUBCATEGORY to expense.subcategory,
            FIELD_EXPENSE_PAYMENT_METHOD to cleanPaymentMethod,
            FIELD_EXPENSE_NOTE to expense.note,
            FIELD_EXPENSE_DATE to expense.date,
            FIELD_EXPENSE_TYPE to typeToSave,
            FIELD_EXPENSE_SPLIT_SHARES to if (typeToSave == EXPENSE_TYPE_SPLIT) {
                expense.splitShares.toFirestoreShares()
            } else {
                null
            },
            FIELD_EXPENSE_SPLIT_PAYERS to if (typeToSave == EXPENSE_TYPE_SPLIT) {
                expense.splitPayers.toFirestoreShares()
            } else {
                null
            },
            FIELD_EXPENSE_UPDATED_BY_UID to actor.uid,
            FIELD_EXPENSE_UPDATED_BY_NAME to actor.name,
            FIELD_EXPENSE_EDIT_COUNT to (expense.editCount + 1),
            FIELD_EXPENSE_UPDATED_AT to FieldValue.serverTimestamp()
        )
        if (mergedHistory.isNotEmpty()) {
            updateData[FIELD_EXPENSE_LAST_EDIT_CHANGES] = mergedHistory
        }
        db.collection(COLLECTION_GROUPS)
            .document(expense.groupId)
            .collection(COLLECTION_EXPENSES)
            .document(expense.id)
            .update(updateData)
            .addOnSuccessListener {
                notifyGroupMembersExpenseEvent(
                    groupId = expense.groupId,
                    action = "edited",
                    isSettlement = expense.isSettlement,
                    category = expense.category,
                    amount = expense.amount,
                    expenseId = expense.id,
                    splitId = expense.splitId.orEmpty()
                )
                onComplete(Result.success(Unit))
            }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    private fun notifyGroupMembersExpenseEvent(
        groupId: String,
        action: String,
        isSettlement: Boolean,
        category: String,
        amount: Double,
        expenseId: String,
        splitId: String
    ) {
        val actor = currentActor()
        val actorUid = actor.uid ?: return
        val actorName = actor.name?.takeIf { it.isNotBlank() } ?: "Someone"
        val groupRef = db.collection(COLLECTION_GROUPS).document(groupId)
        val groupTask = groupRef.get()
        val membersTask = groupRef.collection(COLLECTION_MEMBERS).get()
        Tasks.whenAllComplete(groupTask, membersTask).addOnSuccessListener {
            val groupDoc = groupTask.takeIf { it.isSuccessful }?.result ?: return@addOnSuccessListener
            if (groupDoc.getBoolean(FIELD_GROUP_IS_PERSONAL) == true) return@addOnSuccessListener
            val groupName = groupDoc.getString(FIELD_GROUP_NAME).orEmpty().ifBlank { "Group" }
            val ownerUid = groupDoc.getString(FIELD_GROUP_OWNER_UID).orEmpty()

            val acceptedEmails = (groupDoc.get(FIELD_GROUP_MEMBER_EMAILS) as? List<*>)
                ?.filterIsInstance<String>()
                ?.map { it.trim().lowercase(Locale.ROOT) }
                ?.toSet()
                .orEmpty()
            val pendingEmails = (groupDoc.get(FIELD_GROUP_PENDING_INVITE_EMAILS) as? List<*>)
                ?.filterIsInstance<String>()
                ?.map { it.trim().lowercase(Locale.ROOT) }
                ?.toSet()
                .orEmpty()
            val declinedEmails = (groupDoc.get(FIELD_GROUP_DECLINED_INVITE_EMAILS) as? List<*>)
                ?.filterIsInstance<String>()
                ?.map { it.trim().lowercase(Locale.ROOT) }
                ?.toSet()
                .orEmpty()

            val acceptedMemberUids = membersTask.takeIf { it.isSuccessful }?.result?.documents
                ?.mapNotNull { doc ->
                    val uid = doc.getString(FIELD_MEMBER_USER_UID)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val email = doc.getString(FIELD_MEMBER_EMAIL)?.trim()?.lowercase(Locale.ROOT).orEmpty()
                    val isOwner = uid == ownerUid
                    val isAccepted = isOwner || (
                        email.isNotBlank() &&
                            email in acceptedEmails &&
                            email !in pendingEmails &&
                            email !in declinedEmails
                        )
                    if (isAccepted) uid else null
                }
                .orEmpty()
            val recipients = (acceptedMemberUids + ownerUid).filter { it.isNotBlank() && it != actorUid }.distinct()
            if (recipients.isEmpty()) return@addOnSuccessListener
            val amtText = String.format(Locale.getDefault(), if (amount % 1.0 == 0.0) "%,.0f" else "%,.2f", amount)
            val title = when (action) {
                "added" -> if (isSettlement) "New settlement · $groupName" else "New expense · $groupName"
                "deleted" -> if (isSettlement) "Settlement deleted · $groupName" else "Expense deleted · $groupName"
                else -> if (isSettlement) "Settlement edited · $groupName" else "Expense edited · $groupName"
            }
            val body = when (action) {
                "added" -> if (isSettlement) "$actorName recorded a settlement of ₹$amtText" else "$actorName added $category · ₹$amtText"
                "deleted" -> if (isSettlement) "$actorName deleted a settlement · ₹$amtText" else "$actorName deleted $category · ₹$amtText"
                else -> if (isSettlement) "$actorName edited a settlement · ₹$amtText" else "$actorName edited $category · ₹$amtText"
            }
            val targetExpenseId = if (action == "deleted") "" else expenseId
            val targetSplitId = if (action == "deleted") "" else splitId
            sendInAppNotification(
                recipientUids = recipients,
                type = "expense",
                title = title,
                body = body,
                groupId = groupId,
                groupName = groupName,
                expenseId = targetExpenseId,
                splitId = targetSplitId
            )
        }
    }

    fun deleteExpense(groupId: String, expenseId: String, onComplete: (Result<Unit>) -> Unit) {
        val docRef = db.collection(COLLECTION_GROUPS)
            .document(groupId)
            .collection(COLLECTION_EXPENSES)
            .document(expenseId)
        docRef.get().addOnCompleteListener { snapTask ->
            val snap = snapTask.takeIf { it.isSuccessful }?.result
            val isSettlement = snap?.getBoolean(FIELD_EXPENSE_IS_SETTLEMENT) == true
            val category = snap?.getString(FIELD_EXPENSE_CATEGORY).orEmpty().ifBlank { "Expense" }
            val amount = snap?.getDouble(FIELD_EXPENSE_AMOUNT) ?: 0.0
            docRef.delete()
                .addOnSuccessListener {
                    if (snap != null && snap.exists()) {
                        notifyGroupMembersExpenseEvent(
                            groupId = groupId,
                            action = "deleted",
                            isSettlement = isSettlement,
                            category = category,
                            amount = amount,
                            expenseId = "",
                            splitId = ""
                        )
                    }
                    onComplete(Result.success(Unit))
                }
                .addOnFailureListener { error -> onComplete(Result.failure(error)) }
        }
    }

    fun deleteSplitExpenses(
        groupId: String,
        expenseIds: List<String>,
        onComplete: (Result<Unit>) -> Unit
    ) {
        val expensesRef = db.collection(COLLECTION_GROUPS)
            .document(groupId)
            .collection(COLLECTION_EXPENSES)
        val trimmedIds = expenseIds.take(MAX_BATCH_SIZE)
        val readTasks = trimmedIds.map { id -> expensesRef.document(id).get() }
        Tasks.whenAllComplete(readTasks).addOnCompleteListener {
            val docs = readTasks.mapNotNull { t -> t.takeIf { it.isSuccessful }?.result?.takeIf { d -> d.exists() } }
            val totalAmount = docs.sumOf { it.getDouble(FIELD_EXPENSE_AMOUNT) ?: 0.0 }
            val first = docs.firstOrNull()
            val isSettlement = first?.getBoolean(FIELD_EXPENSE_IS_SETTLEMENT) == true
            val category = first?.getString(FIELD_EXPENSE_CATEGORY).orEmpty().ifBlank { "Expense" }
            val batch = db.batch()
            trimmedIds.forEach { id ->
                batch.delete(expensesRef.document(id))
            }
            batch.commit()
                .addOnSuccessListener {
                    if (first != null) {
                        notifyGroupMembersExpenseEvent(
                            groupId = groupId,
                            action = "deleted",
                            isSettlement = isSettlement,
                            category = category,
                            amount = totalAmount,
                            expenseId = "",
                            splitId = ""
                        )
                    }
                    onComplete(Result.success(Unit))
                }
                .addOnFailureListener { error -> onComplete(Result.failure(error)) }
        }
    }

    fun updateEditHistory(
        groupId: String,
        expenseIds: List<String>,
        encodedHistory: List<String>,
        onComplete: (Result<Unit>) -> Unit
    ) {
        if (expenseIds.isEmpty()) {
            onComplete(Result.success(Unit))
            return
        }
        val expensesRef = db.collection(COLLECTION_GROUPS)
            .document(groupId)
            .collection(COLLECTION_EXPENSES)
        val actor = currentActor()
        val sanitized = sanitizeEditChanges(encodedHistory)
        val payload = mapOf<String, Any?>(
            FIELD_EXPENSE_LAST_EDIT_CHANGES to sanitized,
            FIELD_EXPENSE_UPDATED_BY_UID to actor.uid,
            FIELD_EXPENSE_UPDATED_BY_NAME to actor.name,
            FIELD_EXPENSE_UPDATED_AT to FieldValue.serverTimestamp()
        )
        val batch = db.batch()
        expenseIds.take(MAX_BATCH_SIZE).forEach { id ->
            batch.update(expensesRef.document(id), payload)
        }
        batch.commit()
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }


    /**
     * Migrates a pending email-invited member doc or legacy "owner" placeholder doc so its
     * document ID is the user's real Firebase Auth UID, and updates matching expenses to use
     * that UID as both paidByMemberId and paidByUserUid.
     *
     * Invokes [onComplete] with `true` when any Firestore documents were updated.
     */
    fun linkMemberAndExpensesToUser(
        group: ExpenseGroup,
        userUid: String,
        displayName: String?,
        email: String?,
        members: List<GroupMember>,
        expenses: List<Expense>,
        onComplete: (Boolean) -> Unit
    ) {
        val normalizedEmail = email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val isOwner = group.ownerUid == userUid
        val uidMember = members.firstOrNull { it.id == userUid }
        val emailMember = if (normalizedEmail != null) {
            members.firstOrNull { it.id != userUid && it.email?.equals(normalizedEmail, ignoreCase = true) == true }
        } else {
            null
        }
        val legacyOwnerMember = if (isOwner) {
            members.firstOrNull { it.id == LEGACY_OWNER_MEMBER_ID }
        } else {
            null
        }

        val oldMemberIdsToReplace = listOfNotNull(emailMember?.id, legacyOwnerMember?.id).toSet()
        val needsUidDocCreate = uidMember == null && (emailMember != null || legacyOwnerMember != null)
        val expensesNeedingUpdate = expenses.filter { expense ->
            expense.paidByMemberId in oldMemberIdsToReplace ||
                (expense.paidByMemberId == userUid && expense.paidByUserUid != userUid)
        }

        if (!needsUidDocCreate && oldMemberIdsToReplace.isEmpty() && expensesNeedingUpdate.isEmpty()) {
            onComplete(false)
            return
        }

        val groupRef = db.collection(COLLECTION_GROUPS).document(group.id)
        val membersRef = groupRef.collection(COLLECTION_MEMBERS)
        val expensesRef = groupRef.collection(COLLECTION_EXPENSES)
        val batch = db.batch()

        if (needsUidDocCreate) {
            val source = emailMember ?: legacyOwnerMember!!
            val targetName = if (emailMember != null) {
                emailMember.name.ifBlank { resolveCreatorName(displayName, normalizedEmail) }
            } else {
                resolveCreatorName(displayName, normalizedEmail)
            }
            val targetEmail = if (group.isPersonal) null else (normalizedEmail ?: source.email)
            val createdAtTimestamp = if (source.createdAtMillis > 0L) {
                Timestamp(Date(source.createdAtMillis))
            } else {
                Timestamp.now()
            }
            batch.set(
                membersRef.document(userUid),
                mapOf(
                    FIELD_MEMBER_NAME to targetName,
                    FIELD_MEMBER_NAME_LOWER to targetName.lowercase(Locale.ROOT),
                    FIELD_MEMBER_EMAIL to targetEmail,
                    FIELD_MEMBER_PHONE to source.phone,
                    FIELD_MEMBER_USER_UID to userUid,
                    FIELD_MEMBER_ACTIVE to true,
                    FIELD_MEMBER_CREATED_AT to createdAtTimestamp
                )
            )
        }

        expensesNeedingUpdate.take(MAX_BATCH_SIZE).forEach { expense ->
            batch.update(
                expensesRef.document(expense.id),
                mapOf(
                    FIELD_EXPENSE_PAID_BY_MEMBER_ID to userUid,
                    FIELD_EXPENSE_PAID_BY_USER_UID to userUid,
                    FIELD_EXPENSE_UPDATED_AT to FieldValue.serverTimestamp()
                )
            )
        }

        oldMemberIdsToReplace.forEach { oldId ->
            batch.delete(membersRef.document(oldId))
        }

        if (!group.isPersonal && isOwner && normalizedEmail != null && normalizedEmail !in group.memberEmails) {
            batch.update(groupRef, FIELD_GROUP_MEMBER_EMAILS, FieldValue.arrayUnion(normalizedEmail))
        }

        batch.commit()
            .addOnSuccessListener { onComplete(true) }
            .addOnFailureListener { onComplete(false) }
    }

    private fun migrateLegacyPersonalOwnerMember(
        groupRef: DocumentReference,
        ownerUid: String,
        displayName: String,
        onComplete: () -> Unit
    ) {
        val membersRef = groupRef.collection(COLLECTION_MEMBERS)
        val expensesRef = groupRef.collection(COLLECTION_EXPENSES)
        val ownerDocTask = membersRef.document(ownerUid).get()
        val legacyDocTask = membersRef.document(LEGACY_OWNER_MEMBER_ID).get()
        val expensesTask = expensesRef.whereEqualTo(FIELD_EXPENSE_PAID_BY_MEMBER_ID, LEGACY_OWNER_MEMBER_ID).get()

        Tasks.whenAllComplete(ownerDocTask, legacyDocTask, expensesTask)
            .addOnSuccessListener {
                val legacyDoc = legacyDocTask.takeIf { it.isSuccessful }?.result
                if (legacyDoc == null || !legacyDoc.exists()) {
                    onComplete()
                    return@addOnSuccessListener
                }
                val batch = db.batch()
                val ownerDocExists = ownerDocTask.takeIf { it.isSuccessful }?.result?.exists() == true
                if (!ownerDocExists) {
                    val createdAt = legacyDoc.getTimestamp(FIELD_MEMBER_CREATED_AT) ?: Timestamp.now()
                    batch.set(
                        membersRef.document(ownerUid),
                        mapOf(
                            FIELD_MEMBER_NAME to displayName,
                            FIELD_MEMBER_NAME_LOWER to displayName.lowercase(Locale.ROOT),
                            FIELD_MEMBER_EMAIL to null,
                            FIELD_MEMBER_USER_UID to ownerUid,
                            FIELD_MEMBER_ACTIVE to true,
                            FIELD_MEMBER_CREATED_AT to createdAt
                        )
                    )
                }
                val expenses = expensesTask.takeIf { it.isSuccessful }?.result?.documents.orEmpty()
                expenses.take(MAX_BATCH_SIZE).forEach { doc ->
                    batch.update(
                        doc.reference,
                        mapOf(
                            FIELD_EXPENSE_PAID_BY_MEMBER_ID to ownerUid,
                            FIELD_EXPENSE_PAID_BY_USER_UID to ownerUid,
                            FIELD_EXPENSE_UPDATED_AT to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.delete(membersRef.document(LEGACY_OWNER_MEMBER_ID))
                batch.commit().addOnCompleteListener { onComplete() }
            }
            .addOnFailureListener { onComplete() }
    }

    private fun resolveCreatorName(displayName: String?, email: String?): String =
        displayName?.trim()?.takeIf { it.isNotBlank() }
            ?: email?.substringBefore('@')?.trim()?.takeIf { it.isNotBlank() }
            ?: "You"

    private fun deleteRefsInChunks(
        refs: List<DocumentReference>,
        onComplete: (Result<Unit>) -> Unit
    ) {
        if (refs.isEmpty()) {
            onComplete(Result.success(Unit))
            return
        }
        val chunk = refs.take(MAX_BATCH_SIZE)
        val remaining = refs.drop(MAX_BATCH_SIZE)
        val batch = db.batch()
        chunk.forEach { batch.delete(it) }
        batch.commit()
            .addOnSuccessListener { deleteRefsInChunks(remaining, onComplete) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    private fun DocumentSnapshot.toExpenseGroup(
        expenseCount: Int,
        monthlyTotal: Double,
        thisMonthTotal: Double = 0.0,
        thisMonthExpenseCount: Int = 0,
        lastExpenseDate: String? = null
    ): ExpenseGroup {
        val rawEmails = get(FIELD_GROUP_MEMBER_EMAILS) as? List<*>
        val rawPendingInvites = get(FIELD_GROUP_PENDING_INVITE_EMAILS) as? List<*>
        val rawDeclinedInvites = get(FIELD_GROUP_DECLINED_INVITE_EMAILS) as? List<*>
        val rawViewerEmails = get(FIELD_GROUP_ACTIVITY_VIEWER_EMAILS) as? List<*>
        return ExpenseGroup(
            id = id,
            name = getString(FIELD_GROUP_NAME).orEmpty(),
            expenseCount = expenseCount,
            monthlyTotal = monthlyTotal,
            isPersonal = getBoolean(FIELD_GROUP_IS_PERSONAL) ?: false,
            isMultiFamily = getBoolean(FIELD_GROUP_IS_MULTI_FAMILY) ?: false,
            ownerUid = getString(FIELD_GROUP_OWNER_UID).orEmpty(),
            ownerEmail = getString(FIELD_GROUP_OWNER_EMAIL)?.trim()?.takeIf { it.isNotBlank() },
            memberCount = getLong(FIELD_GROUP_MEMBER_COUNT)?.toInt() ?: 0,
            memberEmails = rawEmails?.filterIsInstance<String>().orEmpty(),
            pendingInviteEmails = rawPendingInvites?.filterIsInstance<String>()
                ?.map { it.trim().lowercase(Locale.ROOT) }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                .orEmpty(),
            declinedInviteEmails = rawDeclinedInvites?.filterIsInstance<String>()
                ?.map { it.trim().lowercase(Locale.ROOT) }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                .orEmpty(),
            activityViewerEmails = rawViewerEmails?.filterIsInstance<String>()
                ?.map { it.trim().lowercase(Locale.ROOT) }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                .orEmpty(),
            createdAtMillis = getTimestamp(FIELD_GROUP_CREATED_AT)?.toDate()?.time ?: 0L,
            thisMonthTotal = thisMonthTotal,
            thisMonthExpenseCount = thisMonthExpenseCount,
            lastExpenseDate = lastExpenseDate
        )
    }

    private object FirestoreProvider {
        @Volatile
        private var configured = false

        fun get(context: Context): FirebaseFirestore {
            val instance = Firebase.firestore
            if (!configured) {
                synchronized(this) {
                    if (!configured) {
                        val isDebuggable =
                            (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
                        if (isDebuggable) {
                            instance.useEmulator("10.0.2.2", 8080)
                        }
                        configured = true
                    }
                }
            }
            return instance
        }
    }

    private companion object {
        const val COLLECTION_USERS = "users"
        const val COLLECTION_NOTIFICATIONS = "notifications"
        const val FIELD_NOTIF_TYPE = "type"
        const val FIELD_NOTIF_TITLE = "title"
        const val FIELD_NOTIF_BODY = "body"
        const val FIELD_NOTIF_GROUP_ID = "groupId"
        const val FIELD_NOTIF_GROUP_NAME = "groupName"
        const val FIELD_NOTIF_EXPENSE_ID = "expenseId"
        const val FIELD_NOTIF_SPLIT_ID = "splitId"
        const val FIELD_NOTIF_CREATED_BY_UID = "createdByUid"
        const val FIELD_NOTIF_IS_READ = "isRead"
        const val FIELD_NOTIF_CREATED_AT = "createdAt"
        const val COLLECTION_GROUPS = "groups"
        const val COLLECTION_FAMILIES = "families"
        const val COLLECTION_MEMBERS = "members"
        const val COLLECTION_EXPENSES = "expenses"
        const val PERSONAL_GROUP_PREFIX = "personal_"
        const val LEGACY_OWNER_MEMBER_ID = "owner"
        const val MAX_BATCH_SIZE = 450

        const val FIELD_GROUP_NAME = "name"
        const val FIELD_GROUP_OWNER_UID = "ownerUid"
        const val FIELD_GROUP_OWNER_EMAIL = "ownerEmail"
        const val FIELD_GROUP_MEMBER_COUNT = "memberCount"
        const val FIELD_GROUP_IS_PERSONAL = "isPersonal"
        const val FIELD_GROUP_IS_MULTI_FAMILY = "isMultiFamily"
        const val FIELD_GROUP_CREATED_AT = "createdAt"
        const val FIELD_GROUP_MEMBER_EMAILS = "memberEmails"
        const val FIELD_GROUP_PENDING_INVITE_EMAILS = "pendingInviteEmails"
        const val FIELD_GROUP_DECLINED_INVITE_EMAILS = "declinedInviteEmails"
        const val FIELD_GROUP_ACTIVITY_VIEWER_EMAILS = "activityViewerEmails"

        const val FIELD_FAMILY_NAME = "name"
        const val FIELD_FAMILY_NAME_LOWER = "nameLower"
        const val FIELD_FAMILY_CUSTOM_RATIO = "customRatio"
        const val FIELD_FAMILY_CREATED_AT = "createdAt"

        const val FIELD_MEMBER_NAME = "name"
        const val FIELD_MEMBER_NAME_LOWER = "nameLower"
        const val FIELD_MEMBER_EMAIL = "email"
        const val FIELD_MEMBER_PHONE = "phone"
        const val FIELD_MEMBER_FAMILY_ID = "familyId"
        const val FIELD_MEMBER_FAMILY = "family"
        const val FIELD_MEMBER_SPLIT_RATIO = "splitRatio"
        const val FIELD_USER_DISPLAY_NAME = "displayName"
        const val FIELD_USER_UPDATED_AT = "updatedAt"

        const val FIELD_MEMBER_INCLUDE_IN_FAMILY_SPLIT = "includeInFamilySplit"
        const val FIELD_MEMBER_HAS_OWNER_NICKNAME = "hasOwnerNickname"
        const val FIELD_MEMBER_USER_UID = "userUid"
        const val FIELD_MEMBER_ACTIVE = "isActive"
        const val FIELD_MEMBER_CREATED_AT = "createdAt"

        const val FIELD_EXPENSE_PAID_BY_MEMBER_ID = "paidByMemberId"
        const val FIELD_EXPENSE_PAID_BY_USER_UID = "paidByUserUid"
        const val FIELD_EXPENSE_AMOUNT = "amount"
        const val FIELD_EXPENSE_CATEGORY = "category"
        const val FIELD_EXPENSE_SUBCATEGORY = "subcategory"
        const val FIELD_EXPENSE_NOTE = "note"
        const val FIELD_EXPENSE_DATE = "date"
        const val FIELD_EXPENSE_SPLIT_ID = "splitId"
        const val FIELD_EXPENSE_TYPE = "expenseType"
        const val FIELD_EXPENSE_SPLIT_SHARES = "splitShares"
        const val FIELD_EXPENSE_SPLIT_PAYERS = "splitPayers"
        const val FIELD_EXPENSE_CREATED_BY_UID = "createdByUid"
        const val FIELD_EXPENSE_CREATED_BY_NAME = "createdByName"
        const val FIELD_EXPENSE_UPDATED_BY_UID = "updatedByUid"
        const val FIELD_EXPENSE_UPDATED_BY_NAME = "updatedByName"
        const val FIELD_EXPENSE_EDIT_COUNT = "editCount"
        const val FIELD_EXPENSE_LAST_EDIT_CHANGES = "lastEditChanges"
        const val FIELD_EXPENSE_IS_SETTLEMENT = "isSettlement"
        const val FIELD_EXPENSE_PAYMENT_METHOD = "paymentMethod"
        const val FIELD_EXPENSE_CREATED_AT = "createdAt"
        const val FIELD_EXPENSE_UPDATED_AT = "updatedAt"
    }

    private fun sanitizeEditChanges(changes: List<String>): List<String> =
        changes.map { it.trim().take(1500) }.filter { it.isNotEmpty() }.take(20)

    private data class AuditActor(val uid: String?, val name: String?)

    private fun currentActor(): AuditActor {
        val user = FirebaseAuth.getInstance().currentUser ?: return AuditActor(null, null)
        val rawName = user.displayName?.trim()?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore('@')?.trim()?.takeIf { it.isNotBlank() }
            ?: "Member"
        return AuditActor(user.uid, rawName.take(80))
    }

    private fun parseShareList(raw: Any?): List<SplitShare> {
        val list = raw as? List<*> ?: return emptyList()
        return list.mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            val memberId = map["memberId"] as? String ?: return@mapNotNull null
            val amount = (map["amount"] as? Number)?.toDouble() ?: return@mapNotNull null
            if (memberId.isBlank() || amount <= 0.0) null else SplitShare(memberId, amount)
        }
    }

    private fun List<SplitShare>.toFirestoreShares(): List<Map<String, Any>>? {
        val valid = filter { it.memberId.isNotBlank() && it.amount > 0.0 }
        if (valid.isEmpty()) return null
        return valid.map { mapOf("memberId" to it.memberId, "amount" to it.amount) }
    }
}

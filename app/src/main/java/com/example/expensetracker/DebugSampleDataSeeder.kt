package com.example.expensetracker

import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Debug-only helper that creates one shared group and one ledger group,
 * each populated with 100 realistic expenses across categories, sub-categories,
 * payment methods, split types, and the past ~5 months.
 */
internal object DebugSampleDataSeeder {

    private data class SeedTemplate(
        val category: String,
        val subcategory: String?,
        val notes: List<String>,
        val minAmount: Int,
        val maxAmount: Int
    )

    private val templates = listOf(
        SeedTemplate("Food", "Tiffins", listOf("Idli & dosa", "Morning tiffin", "Pesarattu"), 80, 320),
        SeedTemplate("Food", "Lunch", listOf("Office lunch", "Thali", "Meals"), 180, 650),
        SeedTemplate("Food", "Curries", listOf("Paneer curry", "Veg curry pack", "Takeaway curry"), 220, 780),
        SeedTemplate("Food", "Dining", listOf("Team dinner", "Family dining", "Weekend dinner"), 600, 2400),
        SeedTemplate("Food", "Tea & Coffee", listOf("Filter coffee", "Evening chai", "Cold coffee"), 60, 280),
        SeedTemplate("Food", "Pizza", listOf("Cheese burst pizza", "Weekend pizza night"), 450, 1250),
        SeedTemplate("Food", "Burger", listOf("Burger combo", "Crispy burgers"), 260, 740),
        SeedTemplate("Food", "Milk & Dairy", listOf("Milk & curd", "Butter & paneer"), 110, 420),
        SeedTemplate("Food", "Fruits", listOf("Fresh fruits", "Apples & bananas"), 160, 580),
        SeedTemplate("Food", "Chicken & Meat", listOf("Fresh chicken", "Mutton pack"), 280, 980),
        SeedTemplate("Transport", "Petrol", listOf("Tank refill", "Bike petrol", "Fuel stop"), 300, 2800),
        SeedTemplate("Transport", "Cab", listOf("Airport cab", "Evening ride", "Late cab"), 180, 1100),
        SeedTemplate("Transport", "Metro", listOf("Metro pass", "Return metro"), 60, 240),
        SeedTemplate("Transport", "Auto", listOf("Station auto", "Market auto"), 50, 220),
        SeedTemplate("Transport", "Train", listOf("Intercity train", "Return ticket"), 450, 2600),
        SeedTemplate("Transport", "Toll Charges", listOf("Highway toll", "FASTag top-up"), 120, 560),
        SeedTemplate("Shopping", "Groceries", listOf("Supermarket run", "Monthly groceries", "Pantry refill"), 500, 3200),
        SeedTemplate("Shopping", "Clothing", listOf("Casual wear", "Festive shopping"), 750, 3600),
        SeedTemplate("Shopping", "Household Items", listOf("Cleaning supplies", "Storage boxes"), 280, 1200),
        SeedTemplate("Shopping", "Electronics & Gadgets", listOf("USB cables", "Power bank", "Earbuds"), 390, 2900),
        SeedTemplate("Shopping", "Personal Care", listOf("Toiletries", "Skincare pack"), 240, 980),
        SeedTemplate("Bills", "Electricity", listOf("Power bill", "Monthly EB"), 950, 3800),
        SeedTemplate("Bills", "Internet", listOf("Broadband bill", "Fiber renewal"), 699, 1499),
        SeedTemplate("Bills", "Mobile", listOf("Mobile recharge", "Postpaid bill"), 299, 899),
        SeedTemplate("Bills", "Gas Bill", listOf("LPG cylinder", "Piped gas"), 850, 1200),
        SeedTemplate("Bills", "Water Bill", listOf("Water tanker", "Municipal water"), 250, 900),
        SeedTemplate("Bills", "House Rent", listOf("Monthly rent", "Shared flat rent"), 6500, 18000),
        SeedTemplate("Bills", "Subscriptions", listOf("Streaming bundle", "Cloud storage"), 199, 799),
        SeedTemplate("Health", "Medicine", listOf("Pharmacy", "First aid kit"), 160, 980),
        SeedTemplate("Health", "Doctor", listOf("Clinic visit", "Consultation"), 400, 1200),
        SeedTemplate("Health", "Fitness", listOf("Gym renewal", "Protein pack"), 800, 2400),
        SeedTemplate("Entertainment", "Movies", listOf("Movie tickets", "IMAX show"), 380, 1400),
        SeedTemplate("Entertainment", "Events", listOf("Concert pass", "Standup show"), 500, 2200),
        SeedTemplate("Entertainment", "Travel", listOf("Weekend getaway", "Resort booking"), 1500, 6500),
        SeedTemplate("Other", null, listOf("Misc expense", "Shared tip", "Courier fee", "Cash adjustment"), 120, 950)
    )

    private val paymentMethods = listOf(
        "Cash", "PhonePe", "GPay", "CRED", "Amazon Pay", "Paytm", "BHIM UPI", "Credit Card", "Bank Transfer"
    )

    private fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0

    private fun splitEqually(ids: List<String>, total: Double): List<Map<String, Any>> {
        if (ids.isEmpty()) return emptyList()
        val base = ((total * 100.0).roundToLong() / ids.size) / 100.0
        var remaining = round2(total - base * ids.size)
        return ids.mapIndexed { idx, id ->
            val amt = if (idx == ids.lastIndex) round2(base + remaining) else base
            if (idx == ids.lastIndex) remaining = 0.0
            mapOf("memberId" to id, "amount" to amt)
        }
    }

    private fun splitByWeights(entries: List<Pair<String, Double>>, total: Double): List<Map<String, Any>> {
        val weightSum = entries.sumOf { it.second }
        if (weightSum <= 0.0) return splitEqually(entries.map { it.first }, total)
        var assigned = 0.0
        return entries.mapIndexed { idx, (id, weight) ->
            val amt = if (idx == entries.lastIndex) {
                round2(total - assigned)
            } else {
                val part = round2(total * (weight / weightSum))
                assigned = round2(assigned + part)
                part
            }
            mapOf("memberId" to id, "amount" to amt)
        }.filter { (it["amount"] as Double) > 0.0 }
    }

    fun seedBothGroups(
        user: FirebaseUser,
        onComplete: (Result<String>) -> Unit
    ) {
        val db = FirebaseFirestore.getInstance()
        val ownerUid = user.uid
        val ownerEmail = user.email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val ownerName = user.displayName?.trim()?.takeIf { it.isNotBlank() }
            ?: ownerEmail?.substringBefore('@')
            ?: "You"
        val random = Random(20270102)

        seedGroup(
            db = db,
            ownerUid = ownerUid,
            ownerName = ownerName,
            ownerEmail = ownerEmail,
            groupName = "Sample Shared Group",
            isMultiFamily = false,
            random = random
        ) { sharedRes ->
            sharedRes.onFailure {
                onComplete(Result.failure(it))
                return@seedGroup
            }
            seedGroup(
                db = db,
                ownerUid = ownerUid,
                ownerName = ownerName,
                ownerEmail = ownerEmail,
                groupName = "Sample Ledger Group",
                isMultiFamily = true,
                random = random
            ) { ledgerRes ->
                ledgerRes.onFailure {
                    onComplete(Result.failure(it))
                    return@seedGroup
                }
                onComplete(
                    Result.success("Created Sample Shared Group & Sample Ledger Group (100 expenses each)")
                )
            }
        }
    }

    private fun seedGroup(
        db: FirebaseFirestore,
        ownerUid: String,
        ownerName: String,
        ownerEmail: String?,
        groupName: String,
        isMultiFamily: Boolean,
        random: Random,
        onComplete: (Result<String>) -> Unit
    ) {
        val rawGroupRef = db.collection("groups").document()
        val groupRef = if (rawGroupRef.id.startsWith("personal_")) {
            db.collection("groups").document("g_${rawGroupRef.id}")
        } else {
            rawGroupRef
        }
        val groupId = groupRef.id
        val initialEmails = if (ownerEmail != null) listOf(ownerEmail) else emptyList()

        val setupBatch = db.batch()
        setupBatch.set(
            groupRef,
            mapOf(
                "name" to groupName,
                "ownerUid" to ownerUid,
                "isPersonal" to false,
                "isMultiFamily" to isMultiFamily,
                "createdAt" to FieldValue.serverTimestamp(),
                "memberEmails" to initialEmails
            )
        )

        val memberIds = mutableListOf<String>()
        val memberFamilyMap = mutableMapOf<String, String>()
        val familyIds = mutableListOf<String>()
        val familyMembersMap = mutableMapOf<String, MutableList<String>>()

        val membersBatch = db.batch()

        if (isMultiFamily) {
            val famNames = listOf("Group 1", "Group 2", "Group 3")
            famNames.forEach { famName ->
                val famRef = groupRef.collection("families").document()
                setupBatch.set(
                    famRef,
                    mapOf(
                        "name" to famName,
                        "nameLower" to famName.lowercase(Locale.ROOT),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                familyIds += famRef.id
                familyMembersMap[famRef.id] = mutableListOf()
            }

            // Owner in Group 1
            setupBatch.set(
                groupRef.collection("members").document(ownerUid),
                mapOf(
                    "name" to ownerName,
                    "nameLower" to ownerName.lowercase(Locale.ROOT),
                    "email" to ownerEmail,
                    "userUid" to ownerUid,
                    "familyId" to familyIds[0],
                    "family" to famNames[0],
                    "splitRatio" to 1.0,
                    "includeInFamilySplit" to true,
                    "isActive" to true,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            memberIds += ownerUid
            memberFamilyMap[ownerUid] = familyIds[0]
            familyMembersMap[familyIds[0]]!!.add(ownerUid)

            val extras = listOf(
                Triple("Ananya", 0, famNames[0]),
                Triple("Kiran", 1, famNames[1]),
                Triple("Meera", 1, famNames[1]),
                Triple("Vikram", 2, famNames[2]),
                Triple("Neha", 2, famNames[2])
            )
            extras.forEach { (name, fIdx, fName) ->
                val mRef = groupRef.collection("members").document()
                membersBatch.set(
                    mRef,
                    mapOf(
                        "name" to name,
                        "nameLower" to name.lowercase(Locale.ROOT),
                        "familyId" to familyIds[fIdx],
                        "family" to fName,
                        "splitRatio" to 1.0,
                        "includeInFamilySplit" to true,
                        "isActive" to true,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                memberIds += mRef.id
                memberFamilyMap[mRef.id] = familyIds[fIdx]
                familyMembersMap[familyIds[fIdx]]!!.add(mRef.id)
            }
        } else {
            // Shared group
            setupBatch.set(
                groupRef.collection("members").document(ownerUid),
                mapOf(
                    "name" to ownerName,
                    "nameLower" to ownerName.lowercase(Locale.ROOT),
                    "email" to ownerEmail,
                    "userUid" to ownerUid,
                    "isActive" to true,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            memberIds += ownerUid

            listOf("Aarav", "Priya", "Rohan", "Sneha").forEach { name ->
                val mRef = groupRef.collection("members").document()
                membersBatch.set(
                    mRef,
                    mapOf(
                        "name" to name,
                        "nameLower" to name.lowercase(Locale.ROOT),
                        "isActive" to true,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                memberIds += mRef.id
            }
        }

        setupBatch.commit()
            .addOnSuccessListener {
                // Create non-owner members in a separate batch so exists(groupPath) passes Firestore rules
                membersBatch.commit()
                    .addOnSuccessListener {
                // Commit 100 expenses in a single batch (well under Firestore's 500-op limit)
                val expBatch = db.batch()
                val nowCal = Calendar.getInstance()
                val expenseCount = 100
                for (i in 0 until expenseCount) {
                    val cal = (nowCal.clone() as Calendar).apply {
                        // Cluster ~25 in current month, remaining spread over past ~5 months
                        val daysAgo = if (i < 25) {
                            random.nextInt(0, maxOf(1, get(Calendar.DAY_OF_MONTH)))
                        } else {
                            random.nextInt(15, 155)
                        }
                        add(Calendar.DAY_OF_YEAR, -daysAgo)
                        set(Calendar.HOUR_OF_DAY, random.nextInt(8, 22))
                        set(Calendar.MINUTE, random.nextInt(0, 60))
                        set(Calendar.SECOND, 0)
                    }
                    val dateStr = ExpenseDateTime.formatForStorage(cal)
                    val paymentMethod = paymentMethods[random.nextInt(paymentMethods.size)]
                    val isSettlement = (i in listOf(14, 34, 54, 74, 92))
                    val expRef = groupRef.collection("expenses").document()

                    if (isSettlement) {
                        val fromId = memberIds[random.nextInt(memberIds.size)]
                        var toId = memberIds[random.nextInt(memberIds.size)]
                        if (toId == fromId) toId = memberIds[(memberIds.indexOf(fromId) + 1) % memberIds.size]
                        val amount = (random.nextInt(2, 16) * 100).toDouble()
                        val payload = mutableMapOf<String, Any?>(
                            "paidByMemberId" to fromId,
                            "paidByUserUid" to if (fromId == ownerUid) ownerUid else null,
                            "amount" to amount,
                            "category" to "Other",
                            "subcategory" to "Settlement",
                            "paymentMethod" to paymentMethod,
                            "note" to "Paid via $paymentMethod",
                            "date" to dateStr,
                            "expenseType" to EXPENSE_TYPE_SPLIT,
                            "splitPayers" to listOf(mapOf("memberId" to fromId, "amount" to amount)),
                            "splitShares" to listOf(mapOf("memberId" to toId, "amount" to amount)),
                            "isSettlement" to true,
                            "createdByUid" to ownerUid,
                            "createdByName" to ownerName,
                            "updatedByUid" to ownerUid,
                            "updatedByName" to ownerName,
                            "editCount" to 0,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        expBatch.set(expRef, payload)
                        continue
                    }

                    val tmpl = templates[i % templates.size]
                    val rawAmt = random.nextInt(tmpl.minAmount, tmpl.maxAmount + 1)
                    // Clean rounded amount (nearest 10) for readability
                    val amount = ((rawAmt + 5) / 10 * 10).coerceAtLeast(20).toDouble()
                    val note = tmpl.notes[random.nextInt(tmpl.notes.size)]

                    val payerCount = if (random.nextInt(100) < 28) 2 else 1
                    val chosenPayers = memberIds.shuffled(random).take(payerCount)
                    val anchorPayer = chosenPayers.first()
                    val splitPayers = splitEqually(chosenPayers, amount)

                    val splitShares: List<Map<String, Any>>
                    val expType: String
                    if (isMultiFamily) {
                        val mode = random.nextInt(100)
                        when {
                            mode < 55 -> {
                                // Equal per person across all or 2 sub-groups
                                val participants = if (random.nextInt(100) < 60) {
                                    memberIds
                                } else {
                                    val chosenFams = familyIds.shuffled(random).take(2)
                                    chosenFams.flatMap { familyMembersMap[it].orEmpty() }
                                }
                                splitShares = splitEqually(participants, amount)
                                expType = EXPENSE_TYPE_SPLIT
                            }
                            mode < 90 -> {
                                // Equal per sub-group (each sub-group's members share equally inside it)
                                val chosenFams = if (random.nextBoolean()) familyIds else familyIds.shuffled(random).take(2)
                                val weighted = chosenFams.flatMap { fid ->
                                    val fMembers = familyMembersMap[fid].orEmpty()
                                    val w = 1.0 / fMembers.size.coerceAtLeast(1)
                                    fMembers.map { mid -> mid to w }
                                }
                                splitShares = splitByWeights(weighted, amount)
                                expType = EXPENSE_TYPE_SPLIT
                            }
                            else -> {
                                // Single sub-group expense
                                val chosenFam = familyIds[random.nextInt(familyIds.size)]
                                val fMembers = familyMembersMap[chosenFam].orEmpty()
                                splitShares = splitEqually(fMembers, amount)
                                expType = EXPENSE_TYPE_SPLIT
                            }
                        }
                    } else {
                        val mode = random.nextInt(100)
                        when {
                            mode < 65 -> {
                                // Equal split among all members
                                splitShares = splitEqually(memberIds, amount)
                                expType = EXPENSE_TYPE_SPLIT
                            }
                            mode < 90 -> {
                                // Equal split among subset (2-4 members)
                                val subset = memberIds.shuffled(random).take(random.nextInt(2, 5))
                                splitShares = splitEqually(subset, amount)
                                expType = EXPENSE_TYPE_SPLIT
                            }
                            else -> {
                                // Solo expense paid & borne by one member
                                splitShares = listOf(mapOf("memberId" to anchorPayer, "amount" to amount))
                                expType = EXPENSE_TYPE_INDIVIDUAL
                            }
                        }
                    }

                    val payload = mutableMapOf<String, Any?>(
                        "paidByMemberId" to anchorPayer,
                        "paidByUserUid" to if (anchorPayer == ownerUid) ownerUid else null,
                        "amount" to amount,
                        "category" to tmpl.category,
                        "subcategory" to tmpl.subcategory,
                        "paymentMethod" to paymentMethod,
                        "note" to note,
                        "date" to dateStr,
                        "expenseType" to expType,
                        "splitPayers" to splitPayers,
                        "splitShares" to splitShares,
                        "createdByUid" to ownerUid,
                        "createdByName" to ownerName,
                        "updatedByUid" to ownerUid,
                        "updatedByName" to ownerName,
                        "editCount" to 0,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    expBatch.set(expRef, payload)
                }

                expBatch.commit()
                    .addOnSuccessListener { onComplete(Result.success(groupId)) }
                    .addOnFailureListener { error -> onComplete(Result.failure(error)) }
                    }
                    .addOnFailureListener { error -> onComplete(Result.failure(error)) }
            }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }
}

package com.example.expensetracker

internal val expenseCategories = listOf(
    "Food",
    "Transport",
    "Shopping",
    "Bills",
    "Health",
    "Entertainment",
    "Home Utilities",
    "Other"
)

data class ExpenseGroup(
    val id: String,
    val name: String,
    val expenseCount: Int,
    val monthlyTotal: Double,
    val isPersonal: Boolean = false,
    val ownerUid: String = "",
    val memberEmails: List<String> = emptyList(),
    val createdAtMillis: Long = 0L
)

data class GroupMember(
    val id: String,
    val groupId: String,
    val name: String,
    val email: String?,
    val phone: String? = null,
    val contribution: Double,
    val isActive: Boolean,
    val userUid: String? = null,
    val createdAtMillis: Long = 0L
)

data class Expense(
    val id: String,
    val groupId: String,
    val paidByMemberId: String,
    val amount: Double,
    val category: String,
    val note: String,
    val date: String,
    val paidByUserUid: String? = null,
    val splitId: String? = null,
    val subcategory: String? = null,
    val createdAtMillis: Long = 0L
)

data class GroupDetails(
    val group: ExpenseGroup,
    val members: List<GroupMember>,
    val expenses: List<Expense>
)

package com.example.expensetracker

data class ExpenseGroup(
    val id: Long,
    val name: String,
    val expenseCount: Int,
    val monthlyTotal: Double,
    val isPersonal: Boolean = false,
    val ownerUid: String? = null
)

data class GroupMember(
    val id: Long,
    val groupId: Long,
    val name: String,
    val email: String?,
    val contribution: Double,
    val isActive: Boolean
)

data class Expense(
    val id: Long,
    val groupId: Long,
    val paidByMemberId: Long,
    val amount: Double,
    val category: String,
    val note: String,
    val date: String
)

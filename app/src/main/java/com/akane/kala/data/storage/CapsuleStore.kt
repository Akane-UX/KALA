package com.akane.kala.data.storage

import com.akane.kala.data.model.CapsuleHeader
import com.akane.kala.data.model.StoredCapsuleRecord

interface CapsuleStore {
    fun insertCapsule(record: StoredCapsuleRecord)
    fun getAllHeaders(): List<CapsuleHeader>
    fun getRecord(capsuleId: String): StoredCapsuleRecord?
    fun markDelivered(capsuleId: String)
    fun markOpened(capsuleId: String, openedAtWallMs: Long)
    fun deleteCapsule(capsuleId: String)
    fun getMaxSeenWallMs(): Long
    fun updateMaxSeenWallMs(wallMs: Long)
}

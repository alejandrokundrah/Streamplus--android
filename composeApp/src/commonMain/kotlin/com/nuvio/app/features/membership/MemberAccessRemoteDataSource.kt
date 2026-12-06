package com.nuvio.app.features.membership

internal object MemberAccessRemoteDataSource {
    suspend fun getMemberAccess(): MemberAccess = MemberAccess.None
}

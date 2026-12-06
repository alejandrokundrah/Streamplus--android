package com.nuvio.app.features.membership

internal object MembershipOverviewRemoteDataSource {
    suspend fun getMembershipOverview(): MembershipOverview = MembershipOverview()
}

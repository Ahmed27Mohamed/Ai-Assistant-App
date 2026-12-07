class BillingManager(
    context: Context,
    private val onProductsLoaded: (subscriptions: List<ProductDetails>, donations: List<ProductDetails>) -> Unit,
    private val onSubscriptionPurchased: (productId: String) -> Unit,
    private val onDonationPurchased: (productId: String) -> Unit,
    private val onError: (String) -> Unit
) : PurchasesUpdatedListener {

    private val billingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
        )
        .enableAutoServiceReconnection()
        .build()

    fun startConnection(onConnected: () -> Unit = {}) {
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    onConnected()
                } else {
                    onError("Billing setup failed: ${billingResult.debugMessage}")
                }
            }

            override fun onBillingServiceDisconnected() {
                onError("Billing service disconnected")
            }
        })
    }

    fun queryProducts() {
        val subsProducts = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId("lite_monthly")
                .setProductType(BillingClient.ProductType.SUBS)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId("basic_monthly")
                .setProductType(BillingClient.ProductType.SUBS)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId("premium_monthly")
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        )

        val donationProducts = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId("donation_2")
                .setProductType(BillingClient.ProductType.INAPP)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId("donation_5")
                .setProductType(BillingClient.ProductType.INAPP)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId("donation_30")
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        )

        billingClient.queryProductDetailsAsync(
            QueryProductDetailsParams.newBuilder()
                .setProductList(subsProducts)
                .build()
        ) { billingResult, queryResult ->

            if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                onError("Failed to load subscriptions: ${billingResult.debugMessage}")
                return@queryProductDetailsAsync
            }

            val subscriptions = queryResult.productDetailsList ?: emptyList()

            billingClient.queryProductDetailsAsync(
                QueryProductDetailsParams.newBuilder()
                    .setProductList(donationProducts)
                    .build()
            ) { billingResult2, queryResult2 ->

                if (billingResult2.responseCode != BillingClient.BillingResponseCode.OK) {
                    onError("Failed to load donations: ${billingResult2.debugMessage}")
                    return@queryProductDetailsAsync
                }

                val donations = queryResult2.productDetailsList ?: emptyList()
                onProductsLoaded(subscriptions, donations)
            }
        }
    }

    fun launchSubscriptionPurchase(activity: Activity, productDetails: ProductDetails) {
        val offerToken = productDetails.subscriptionOfferDetails
            ?.firstOrNull()
            ?.offerToken

        if (offerToken == null) {
            onError("No subscription offer token found")
            return
        }

        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(productDetails)
            .setOfferToken(offerToken)
            .build()

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()

        billingClient.launchBillingFlow(activity, flowParams)
    }

    fun launchDonationPurchase(activity: Activity, productDetails: ProductDetails) {
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(productDetails)
            .build()

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()

        billingClient.launchBillingFlow(activity, flowParams)
    }

    override fun onPurchasesUpdated(
        billingResult: BillingResult,
        purchases: MutableList<Purchase>?
    ) {
        if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
            purchases.forEach { handlePurchase(it) }
        } else if (billingResult.responseCode != BillingClient.BillingResponseCode.USER_CANCELED) {
            onError("Purchase failed: ${billingResult.debugMessage}")
        }
    }

    private fun handlePurchase(purchase: Purchase) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return

        val productId = purchase.products.firstOrNull() ?: return

        when (productId) {
            "lite_monthly", "basic_monthly", "premium_monthly" -> {
                acknowledgeIfNeeded(purchase) {
                    onSubscriptionPurchased(productId)
                }
            }

            "donation_2", "donation_5", "donation_30" -> {
                acknowledgeIfNeeded(purchase) {
                    consumePurchase(purchase) {
                        onDonationPurchased(productId)
                    }
                }
            }
        }
    }

    private fun acknowledgeIfNeeded(
        purchase: Purchase,
        onDone: () -> Unit
    ) {
        if (purchase.isAcknowledged) {
            onDone()
            return
        }

        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()

        billingClient.acknowledgePurchase(params) { result ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                onDone()
            } else {
                onError("Acknowledge failed: ${result.debugMessage}")
            }
        }
    }

    private fun consumePurchase(
        purchase: Purchase,
        onDone: () -> Unit
    ) {
        val params = ConsumeParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()

        billingClient.consumeAsync(params) { result, _ ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                onDone()
            } else {
                onError("Consume failed: ${result.debugMessage}")
            }
        }
    }

    fun endConnection() {
        billingClient.endConnection()
    }
}
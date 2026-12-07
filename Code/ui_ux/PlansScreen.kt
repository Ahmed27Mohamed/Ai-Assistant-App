enum class PlanType {
    FREE, LITE, BASIC, PREMIUM
}

data class PlanUiModel(
    val type: PlanType,
    val titleRes: Int,
    val monthlyPriceRes: Int,
    val saveLabelRes: Int,
    val featuresRes: List<Int>
)

@SuppressLint("RememberReturnType")
@Composable
fun PlanScreen(
    navController: NavController,
    onSelectPlan: (PlanType, Boolean) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val activity = context as Activity
    var autoRenewal by remember { mutableStateOf(true) }
    var selectedPlan by remember { mutableStateOf<PlanType?>(null) }
    var currentUserPlan by remember { mutableStateOf<PlanType?>(null) }
    var isLoadingPlan by remember { mutableStateOf(true) }
    var subscriptionProducts by remember { mutableStateOf<List<ProductDetails>>(emptyList()) }
    var billingError by remember { mutableStateOf<String?>(null) }

    val billingManager = remember {
        BillingManager(
            context = context,
            onProductsLoaded = { subscriptions, _ ->
                subscriptionProducts = subscriptions
            },
            onSubscriptionPurchased = { productId ->
                val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return@BillingManager
                val firebasePlan = when (productId) {
                    "lite_monthly" -> "lite"
                    "basic_monthly" -> "basic"
                    "premium_monthly" -> "premium"
                    else -> "free"
                }

                FirebaseDatabase.getInstance().reference
                    .child("users")
                    .child(uid)
                    .updateChildren(
                        mapOf(
                            "plan" to firebasePlan,
                            "autoRenewal" to autoRenewal,
                            "updatedAt" to System.currentTimeMillis()
                        )
                    )
            },
            onDonationPurchased = {},
            onError = { billingError = it }
        )
    }

    DisposableEffect(Unit) {
        billingManager.startConnection {
            billingManager.queryProducts()
        }
        onDispose {
            billingManager.endConnection()
        }
    }

    val selectedSubscriptionProduct: ProductDetails? = remember(selectedPlan, subscriptionProducts) {
        when (selectedPlan) {
            PlanType.BASIC -> subscriptionProducts.firstOrNull { it.productId == "basic_monthly" }
            PlanType.PREMIUM -> subscriptionProducts.firstOrNull { it.productId == "premium_monthly" }
            PlanType.FREE -> null
            PlanType.LITE -> subscriptionProducts.firstOrNull { it.productId == "lite_monthly" }
            null -> null
        }
    }

    val plans = remember {
        listOf(
            PlanUiModel(
                type = PlanType.FREE,
                titleRes = R.string.plan_free,
                monthlyPriceRes = R.string.price_free,
                saveLabelRes = R.string.save_starter,
                featuresRes = listOf(
                    R.string.free_feature_1,
                )
            ),
            PlanUiModel(
                type = PlanType.LITE,
                titleRes = R.string.plan_lite,
                monthlyPriceRes = R.string.price_lite,
                saveLabelRes = R.string.save_10,
                featuresRes = listOf(
                    R.string.lite_feature_1,
                    R.string.lite_feature_2,
                    R.string.lite_feature_3,
                    R.string.lite_feature_4
                )
            ),
            PlanUiModel(
                type = PlanType.BASIC,
                titleRes = R.string.plan_basic,
                monthlyPriceRes = R.string.price_basic,
                saveLabelRes = R.string.save_20,
                featuresRes = listOf(
                    R.string.basic_feature_1,
                    R.string.basic_feature_2,
                    R.string.basic_feature_3,
                    R.string.basic_feature_4
                )
            ),
            PlanUiModel(
                type = PlanType.PREMIUM,
                titleRes = R.string.plan_premium,
                monthlyPriceRes = R.string.price_premium,
                saveLabelRes = R.string.save_35,
                featuresRes = listOf(
                    R.string.premium_feature_1,
                    R.string.premium_feature_2,
                    R.string.premium_feature_3,
                    R.string.premium_feature_4,
                    R.string.premium_feature_5
                )
            )
        )
    }

    LaunchedEffect(Unit) {
        try {
            val uid = FirebaseAuth.getInstance().currentUser?.uid
            if (uid != null) {
                val snapshot = FirebaseDatabase.getInstance().reference
                    .child("users")
                    .child(uid)
                    .get()
                    .await()

                val planFromFirebase = snapshot.child("plan")
                    .getValue(String::class.java)
                    ?.trim()
                    ?.lowercase()

                val autoRenewFromFirebase = snapshot.child("autoRenewal")
                    .getValue(Boolean::class.java)

                val mappedPlan = when (planFromFirebase) {
                    "free" -> PlanType.FREE
                    "lite" -> PlanType.LITE
                    "basic" -> PlanType.BASIC
                    "premium" -> PlanType.PREMIUM
                    else -> PlanType.FREE
                }

                currentUserPlan = mappedPlan
                selectedPlan = mappedPlan
                autoRenewal = autoRenewFromFirebase ?: true
            } else {
                currentUserPlan = PlanType.FREE
                selectedPlan = PlanType.FREE
            }
        } catch (_: Exception) {
            currentUserPlan = PlanType.FREE
            selectedPlan = PlanType.FREE
        } finally {
            isLoadingPlan = false
        }
    }

    if (isLoadingPlan || selectedPlan == null || currentUserPlan == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFF3F3F3)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.loading),
                color = Color.Black,
                fontSize = 16.sp
            )
        }
        return
    }

    val selectedPlanData = plans.first { it.type == selectedPlan!! }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.primary)
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { navController.popBackStack() }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
            }

            Text(
                text = stringResource(R.string.back),
                color = MaterialTheme.colorScheme.secondary,
                fontSize = 13.sp
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.upgrade_to_premium),
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.enable_auto_renewal),
                    color = MaterialTheme.colorScheme.secondary,
                    fontSize = 13.sp
                )

                Spacer(modifier = Modifier.width(8.dp))

                Switch(
                    checked = autoRenewal,
                    onCheckedChange = { autoRenewal = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF5B4CFF),
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = Color.Gray
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        plans.forEach { plan ->
            SubscriptionPlanCard(
                plan = plan,
                selected = selectedPlan == plan.type,
                onClick = {
                    selectedPlan = plan.type
                }
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        Spacer(modifier = Modifier.height(8.dp))

        FeaturesCard(
            features = selectedPlanData.featuresRes
        )

        Spacer(modifier = Modifier.height(16.dp))

        SubscriptionActionButton(
            selectedPlan = selectedPlan!!,
            currentPlan = currentUserPlan!!,
            autoRenewal = autoRenewal,
            onContinue = {
                if (selectedPlan == PlanType.FREE) return@SubscriptionActionButton
                val product = selectedSubscriptionProduct ?: return@SubscriptionActionButton
                billingManager.launchSubscriptionPurchase(activity, product)
            }
        )

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun SubscriptionPlanCard(
    plan: PlanUiModel,
    selected: Boolean,
    onClick: () -> Unit
) {
    val containerColor = if (selected) {
        Brush.linearGradient(
            listOf(Color(0xFF6A5BFF), Color(0xFF4D3DFF))
        )
    } else {
        Brush.linearGradient(
            listOf(MaterialTheme.colorScheme.onSecondary, MaterialTheme.colorScheme.onSecondary)
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.Transparent
        )
    ) {
        Box(
            modifier = Modifier
                .background(containerColor)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlanSelectionIndicator(selected = selected)

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(plan.titleRes),
                        color = if (selected) Color.White else MaterialTheme.colorScheme.secondary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Medium
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Box(
                        modifier = Modifier
                            .background(
                                color = if (selected) Color.White else Color(0xFFEDE6FF),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = stringResource(plan.saveLabelRes),
                            color = Color(0xFF6C63FF),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Text(
                    text = stringResource(plan.monthlyPriceRes),
                    color = if (selected) Color.White else Color(0xFF9AA3AD),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun PlanSelectionIndicator(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(18.dp)
            .background(
                color = if (selected) Color(0xFFE7E2FF) else MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(4.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = Color(0xFF6C63FF),
                modifier = Modifier.size(12.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .background(Color.Transparent, RoundedCornerShape(3.dp))
            )
        }
    }
}

@Composable
private fun FeaturesCard(
    features: List<Int>
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.onSecondary
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp)
        ) {
            Text(
                text = stringResource(R.string.includes),
                color = MaterialTheme.colorScheme.secondary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(14.dp))

            features.forEachIndexed { index, featureRes ->
                FeatureItem(text = stringResource(featureRes))
                if (index != features.lastIndex) {
                    Spacer(modifier = Modifier.height(14.dp))
                }
            }

            Spacer(modifier = Modifier.height(30.dp))
        }
    }
}

@Composable
private fun FeatureItem(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.secondary,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.width(10.dp))

        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = Color(0xFF5B4CFF),
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun SubscriptionActionButton(
    selectedPlan: PlanType,
    currentPlan: PlanType,
    autoRenewal: Boolean,
    onContinue: () -> Unit
) {
    val isCurrentPlan = selectedPlan == currentPlan
    val buttonText = if (isCurrentPlan) {
        stringResource(R.string.current_plan)
    } else {
        if (autoRenewal) stringResource(R.string.continue_payment)
        else stringResource(R.string.continue_text)
    }

    Button(
        onClick = onContinue,
        enabled = !isCurrentPlan,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isCurrentPlan) Color(0xFF9FA4AE) else Color(0xFF5B4CFF),
            disabledContainerColor = Color(0xFF9FA4AE)
        )
    ) {
        Text(
            text = buttonText,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
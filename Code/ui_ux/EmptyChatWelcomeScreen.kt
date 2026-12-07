

@Composable
fun EmptyChatWelcomeScreen(
    userName: String,
    onSuggestionClick: (String) -> Unit
) {

    val isArabic = Locale.getDefault().language == "ar"

    val title = if (isArabic)
        "كيف يمكنني مساعدتك اليوم؟"
    else
        "How can I help you today?"

    val suggestions = remember {
        getRandomSuggestions(isArabic)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(bottom = 60.dp)
            .padding(horizontal = 22.dp),
        verticalArrangement = Arrangement.Center
    ) {

        Text(
            text = "Hi, $userName",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFC6D6DF)
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = title,
            fontSize = 34.sp,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onBackground,
            lineHeight = 40.sp
        )

        Spacer(modifier = Modifier.height(35.dp))

        suggestions.chunked(2).forEach { rowItems ->

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowItems.forEach { text ->

                    SuggestionCard(
                        text = text,
                        onClick = {
                            onSuggestionClick(text)
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
fun SuggestionCard(
    text: String,
    onClick: () -> Unit
) {

    Card(
        modifier = Modifier
            .height(75.dp)
            .width(150.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color(0xFFE5E5E5)),
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        )
    ) {

        Column(
            modifier = Modifier.fillMaxHeight().padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = text,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                fontSize = 12.sp
            )
        }
    }
}

fun getRandomSuggestions(ar: Boolean): List<String> {

    val list = if (ar) {
        listOf(
            "إيه التريند اللي فاتني النهاردة؟✨",
            "رشحلي فيلم سهرة يظبط المود🍿🎥",
            "حكاية قبل النوم (للكبار)✨🌌",
            "حكاية قبل النوم (للصغار)✨🌌",
            "لخصلي أهم أخبار العالم في دقيقة🌐",
            "تحليل ماتشات النهاردة.. مين اللي هيكسب؟⚽",
            "ألبس إيه النهاردة على حسب الجو؟😉",
            "هناكل إيه النهاردة؟ (حيرة كل يوم)🍗",
            "خروجة رايقة على قد الإيد😉",
            "أماكن جديدة في القاهرة لازم أجربها🔥✨",
            "نروح فين في الويك إند؟🎡🎠",
            "عايز مكان هادي أذاكر/أشتغل فيه😌",
            "نصيف فين السنادي؟🌞🌝",
            "تخطيط لرحلة يوم واحد (Day-use)❤️🧡💛",
            "كلمة تشجيعية تبدأ بيها يومك🥊",
            "أرشحلك كتاب يغير تفكيرك في الحياة📚",
            "ساعدني أكتب CV يخلي الشركات تجري ورايا✍️",
            "إزاي أعمل فلوس من الـ AI؟💵",
            "إزاي أتكلم إنجليزي لحد ما أبقى برنس؟🪄",
            "نصيحة للحياة 💡",
            "عايز أتعلم أرسم.. أبدأ منين؟🖌️🎨",
            "عايز أتعلم أطبخ أكلة تشرفني قدام الضيوف🍝🥘",
            "إزاي أربي زرع في البلكونة وما يموتش مني؟🌹",
            "إزاي أبدأ أتعلم المونتاج؟🎬",
            "إزاي أبدأ أتعلم البرمجة؟💻",
            "إزاي أبدأ أتعلم إنجليزي؟📖",
            "أفكار فيديوهات يوتيوب جديدة🔥",
            "إزاي أكون يوتيوبر ناجح؟💡",
            "إزاي أسوق لنفسي على السوشيال ميديا🧞",
            "أساسيات التصوير بالموبايل📱📸",
            "تعليم الرسم ديجيتال🖌️",
            "إزاي أظبط صوتي في الغناء🎤",
            "ألعاب موبايل جديدة لازم أجربها👾🎮",
            "أرشحلي لعبة أونلاين ممتعة🔥"

        )
    } else {
        listOf(
            "What’s trending today? ✨",
            "Recommend me a movie 🍿",
            "Best series to watch 🎥",
            "Bedtime story 🌙",
            "Summarize world news in 1 minute 🌍",
            "Football predictions ⚽",
            "What should I wear today? 👕",
            "What should I eat today? 🍔",
            "Chill places to go nearby ☕",
            "New places to visit in Cairo 🔥",
            "Weekend plan ideas 🎡",
            "Quiet place to study 📚",
            "Vacation ideas 🌴",
            "One-day trip plan 🧳",
            "Motivate me 💪",
            "Book recommendation 📖",
            "Help me write a CV ✍️",
            "How to make money with AI 💰",
            "How to improve English 🗣️",
            "Life advice 💡",
            "How to start drawing 🎨",
            "Learn cooking basics 🍳",
            "How to grow plants 🌱",
            "Start video editing 🎬",
            "Learn programming 💻",
            "Learn English fast 📘",
            "YouTube video ideas 🔥",
            "How to become a content creator 🎥",
            "Personal branding tips 📱",
            "Mobile photography tips 📸",
            "Digital art basics 🖌️",
            "Improve singing voice 🎤",
            "Best mobile games 👾",
            "Fun online games 🎮"

        )
    }

    return list.shuffled().take(2)
}
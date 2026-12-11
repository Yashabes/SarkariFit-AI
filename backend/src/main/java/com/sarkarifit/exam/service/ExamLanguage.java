package com.sarkarifit.exam.service;

import com.sarkarifit.exam.model.ExamComparison.Labels;
import com.sarkarifit.exam.model.ExamComparison.Language;
import com.sarkarifit.exam.model.ExamComparison.StepType;

final class ExamLanguage {

    private ExamLanguage() {}

    static Labels labels(Language language) {
        return language == Language.HI
                ? new Labels("शैक्षणिक योग्यता", "आयु", "शुल्क", "वेतन", "आवेदन की तिथियाँ", "चयन के चरण",
                        "पाठ्यक्रम", "जानकारी उपलब्ध नहीं", "साझा विषय", "किसी एक पद के विषय", "संभावित समानताएँ")
                : new Labels("Qualifications", "Age", "Fees", "Pay", "Application dates", "Selection stages",
                        "Syllabus", "Unknown", "Common topics", "Topics found for one post", "Possible matches");
    }

    static String scope(Language language) {
        return language == Language.HI
                ? "तुलना अनुमोदित उद्धरणों तक सीमित है। कोई विषय केवल एक पद में दिखे तो भी दूसरे पद के आधिकारिक पाठ्यक्रम में वह हो सकता है। संभावित समानताओं की पुष्टि करें।"
                : "Comparison covers the approved excerpts. A topic found for one post may appear in another official syllabus. Verify any possible matches.";
    }

    static String advice(Language language, StepType step) {
        return switch (step) {
            case SHARED_TOPICS -> language == Language.HI
                    ? "पहले साझा विषय पढ़ें। हर विषय का अभ्यास करें और गलतियों को दोबारा देखें।"
                    : "Begin with the shared topics. Practice each topic and review your mistakes before moving on.";
            case POST_TOPICS -> language == Language.HI
                    ? "इस पद के लिए दिए गए विषयों का अलग से अभ्यास करें। आधिकारिक पाठ्यक्रम से विषय की सीमा जाँचें।"
                    : "Set aside a practice block for these topics. Check the official syllabus for the scope of each topic.";
            case CHECK_OFFICIAL_SYLLABUS -> language == Language.HI
                    ? "अभ्यास योजना तय करने से पहले आधिकारिक सूचना और पाठ्यक्रम के परिशिष्ट की जाँच करें।"
                    : "Check the official notice and its syllabus annexure before committing to a study plan.";
            case CHECK_SELECTION_STAGES -> language == Language.HI
                    ? "आधिकारिक सूचना में दिए गए चयन चरणों की सूची बनाएँ और हर चरण के लिए तैयारी का समय तय करें।"
                    : "Make a checklist of the cited selection stages and reserve preparation time for each stage.";
        };
    }
}

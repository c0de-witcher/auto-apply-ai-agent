# 🚀 Auto-Apply AI Agent: Autonomous Job Application System

An enterprise-grade, autonomous job application bot built with **Java, Spring Boot, Selenium, and LLMs (Groq/Gemini API)**. This system doesn't just click buttons; it acts as an autonomous AI agent capable of navigating complex, dynamic recruiter chatbots, bypassing React-based UI traps, and smartly matching candidate profiles to job requirements.

## ✨ Key Features

* 🧠 **Autonomous Chatbot Solver:** Integrates with LLMs to dynamically read recruiter questions, analyze a compact candidate profile, and autonomously select or type the most accurate answers (Pills, Textboxes, Dates, Radio buttons).
* 🛡️ **Advanced React DOM Bypassing:** Overcomes standard Selenium limitations against React UIs using custom JavaScript event dispatchers (`PointerEvent`, `MouseEvent`, `Event('input')`) to trigger complex state changes and bypass `readonly` traps.
* 🧩 **Resilient 3-Layer JSON Parser:** Hardened against LLM hallucinations. It features a custom 3-layer parser (Direct Parse ➔ Comma Injection ➔ Regex Extraction) to ensure the bot never crashes due to broken JSON responses.
* 🚦 **Smart State & Control Flow:** Replaces blind `Thread.sleep()` with intelligent, state-driven DOM polling. It remembers previous chatbot states to handle dynamic re-renders and server delays seamlessly.
* ⏸️ **Graceful Thread Control:** Built-in `volatile` flags for thread-safe Pause, Resume, and Stop capabilities without terminating the underlying WebDriver abruptly.

## 🛠️ Technology Stack

* **Backend:** Java 17+, Spring Boot
* **Automation:** Selenium WebDriver
* **AI Integration:** Groq API / Gemini API (Custom Model Fallback System)
* **JSON Processing:** Jackson (with custom fault-tolerance)
* **Architecture:** Component-based, modular (Interface-driven platform bots)

## 💡 How the AI Engine Works

When the bot encounters a dynamic recruiter chatbot (e.g., Naukri.com), it executes the following sequence:
1. **Extraction:** Intelligently extracts the latest question and all visible interactive elements (ignoring background UI).
2. **Contextualization:** Packages the question, available options, and the candidate's profile into an optimized prompt.
3. **Inference:** Calls the LLM to decide the best path forward (e.g., matching "No" for "Career Break" or formatting a date as "MM/YYYY").
4. **Execution:** Uses Deep JS Injection to safely click or type the AI's decision, tricking the frontend framework into registering the input.

## ⚙️ Installation & Setup

1. **Clone the repository:**
   ```bash
   git clone [https://github.com/c0de-witcher/auto-apply-ai-agent.git](https://github.com/c0de-witcher/auto-apply-ai-agent.git)

2. **Configure application properties:**
   Open `src/main/resources/application.properties` and add your API keys:
   ```properties
   gemini.api.key=YOUR_API_KEY
   gemini.api.url=YOUR_API_ENDPOINT
   ai.model=groq/compound
   spring.datasource.username=YOUR_DATABASE_NAME
   spring.datasource.password=YOUR_DATABASE_PASSWORD
   ```
   


4. **Run the Application:**
   ```properties
   ./mvnw spring-boot:run
   ```

**Youtube video link:**
 ```properties
   https://youtu.be/DVTWIhePUYQ
   ```
   
<img width="1919" height="1035" alt="Screenshot_2026-08-29_20-20-30" src="https://github.com/user-attachments/assets/d0b1d96f-9cdd-446c-8541-fd35409197a6" />
<img width="1919" height="1035" alt="Screenshot_2026-08-29_20-20-39" src="https://github.com/user-attachments/assets/09fee657-d29f-4270-85a8-cfd81ecf61db" />
<img width="1919" height="1035" alt="Screenshot_2026-08-29_20-22-53" src="https://github.com/user-attachments/assets/345073e8-1b26-45c9-ab37-608e35f6be8d" /><img width="752" height="728" alt="Screenshot_2026-08-29_21-34-11" src="https://github.com/user-attachments/assets/0824de49-24ac-4a68-8ce6-0d82e7612216" />
<img width="752" height="728" alt="Screenshot_2026-08-29_21-34-18" src="https://github.com/user-attachments/assets/51fded3a-08ac-4a8c-8b56-ad3a61d0cebf" />

<img width="1919" height="1035" alt="Screenshot_2026-08-29_20-23-09" src="https://github.com/user-attachments/assets/dbe24a2f-59c2-4a92-8aed-03f0fd1ee156" />




















   

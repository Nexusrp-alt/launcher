#include "../../main.h"
#include "../gui.h"
#include "../../game/game.h"
#include "../../log.h"
#include "../settings.h"
#include "../java/jniutil.h"
#include "chat.h"

extern Chat* pChat;

extern CGame* pGame;
extern UI* pUI;
extern CSettings* pSettings;
extern CJavaWrapper* pJavaWrapper;

/* Keyboard */

Keyboard::Keyboard()
{
	m_input = new KeyboardInput();
	this->addChild(m_input);


	m_layoutLowerENG = new KeyboardLayoutLowerENG();
	this->addChild(m_layoutLowerENG);
	m_layoutLowerENG->setPadding(0.0f);
	m_layoutLowerENG->setSpacing(0.0f);
	m_layoutLowerENG->setVisible(false);

	m_layoutUpperENG = new KeyboardLayoutUpperENG();
	this->addChild(m_layoutUpperENG);
	m_layoutUpperENG->setPadding(0.0f);
	m_layoutUpperENG->setSpacing(0.0f);
	m_layoutUpperENG->setVisible(false);

	m_layoutLowerRU = new KeyboardLayoutLowerRU();
	this->addChild(m_layoutLowerRU);
	m_layoutLowerRU->setPadding(0.0f);
	m_layoutLowerRU->setSpacing(0.0f);
	m_layoutLowerRU->setVisible(false);

	m_layoutUpperRU = new KeyboardLayoutUpperRU();
	this->addChild(m_layoutUpperRU);
	m_layoutUpperRU->setPadding(0.0f);
	m_layoutUpperRU->setSpacing(0.0f);
	m_layoutUpperRU->setVisible(false);


	m_layoutNUM = new KeyboardLayoutNUM();
	this->addChild(m_layoutNUM);
	m_layoutNUM->setPadding(0.0f);
	m_layoutNUM->setSpacing(0.0f);
	m_layoutNUM->setVisible(false);

	m_activeLayout = m_layoutLowerENG;
	m_activeLayoutType = KeyboardLayout::Type::ENG_LOWER;
	m_activeLayout->setVisible(true);

	m_history = new KeyboardHistory();
}

void Keyboard::performLayout()
{
	m_input->setFixedSize(ImVec2(width(), UISettings::keyboardRowHeight()));
	m_input->setPosition(ImVec2(0.0f, 0.0f));

	/* ENG */
	m_layoutLowerENG->setFixedSize(ImVec2(width(), height() - m_input->height()));
	m_layoutLowerENG->setPosition(ImVec2(0.0f, UISettings::keyboardRowHeight()));
	m_layoutUpperENG->setFixedSize(ImVec2(width(), height() - m_input->height()));
	m_layoutUpperENG->setPosition(ImVec2(0.0f, UISettings::keyboardRowHeight()));

	/* RU */
	m_layoutLowerRU->setFixedSize(ImVec2(width(), height() - m_input->height()));
	m_layoutLowerRU->setPosition(ImVec2(0.0f, UISettings::keyboardRowHeight()));
	m_layoutUpperRU->setFixedSize(ImVec2(width(), height() - m_input->height()));
	m_layoutUpperRU->setPosition(ImVec2(0.0f, UISettings::keyboardRowHeight()));

	/* NUM */
	m_layoutNUM->setFixedSize(ImVec2(width(), height() - m_input->height()));
	m_layoutNUM->setPosition(ImVec2(0.0f, UISettings::keyboardRowHeight()));

	Widget::performLayout();
}

void Keyboard::draw(ImGuiRenderer* renderer)
{
	renderer->drawRect(absolutePosition(), absolutePosition() + size(), UISettings::keyboardBackgroundColor(), true);
	Widget::draw(renderer);
}

void Keyboard::setActiveLayout(KeyboardLayout::Type type)
{
	m_activeLayout->setVisible(false);

	switch (type)
	{
		case KeyboardLayout::Type::ENG_LOWER:
			m_layoutLowerENG->setVisible(true);
			m_activeLayout = m_layoutLowerENG;
			break;

		case KeyboardLayout::Type::ENG_UPPER:
			m_layoutUpperENG->setVisible(true);
			m_activeLayout = m_layoutUpperENG;
			break;

		case KeyboardLayout::Type::RU_LOWER:
			m_layoutLowerRU->setVisible(true);
			m_activeLayout = m_layoutLowerRU;
			break;

		case KeyboardLayout::Type::RU_UPPER:
			m_layoutUpperRU->setVisible(true);
			m_activeLayout = m_layoutUpperRU;
			break;

		case KeyboardLayout::Type::NUM:
			m_layoutNUM->setVisible(true);
			m_activeLayout = m_layoutNUM;
			break;
	}

	m_activeLayoutType = type;
}

void Keyboard::changeCase(KeyboardLayout::KeyCase key_case)
{
	switch (key_case)
	{
		case KeyboardLayout::KeyCase::LOWER:
			if (m_activeLayoutType == KeyboardLayout::Type::ENG_UPPER) setActiveLayout(KeyboardLayout::Type::ENG_LOWER);

			if (m_activeLayoutType == KeyboardLayout::Type::RU_UPPER) setActiveLayout(KeyboardLayout::Type::RU_LOWER);

			break;

		case KeyboardLayout::KeyCase::UPPER:
			if (m_activeLayoutType == KeyboardLayout::Type::ENG_LOWER) setActiveLayout(KeyboardLayout::Type::ENG_UPPER);

			if (m_activeLayoutType == KeyboardLayout::Type::RU_LOWER) setActiveLayout(KeyboardLayout::Type::RU_UPPER);

			break;
	}


}

void Keyboard::show(Widget* caller)
{
    if(pJavaWrapper != NULL) {
        pJavaWrapper->HideSpeed(); 
        pJavaWrapper->HideHudLogo();
    }
    
    if(pSettings->Get().iAndroidKeyboard)
    {
        pJavaWrapper->ShowKeyboard();
    }
    else {
        m_history->reset();
        m_input->clear();
        this->setVisible(true);
        pGame->EnableGameInput(false);
    }
    m_caller = caller;
}
 
void Keyboard::hide()
{
    if(pSettings->Get().iAndroidKeyboard)
    {
        pJavaWrapper->HideKeyboard();
    }
    // v1.23: fechar o teclado SEMPRE devolve o jogo -- visivel=false,
    // input religado e flag do chat limpa, nos dois modos. Antes o
    // modo Android nao religava o input nem limpava a flag: botoes
    // de andar/atirar/mirar/correr mortos ate o proximo envio.
    this->setVisible(false);
    if (pGame) pGame->EnableGameInput(true);
    if (pChat) pChat->setKeyboardActive(false);
    
    if(pJavaWrapper != NULL) { 
        pJavaWrapper->ShowHudLogo();
    }
    
    m_caller = nullptr;
}

void Keyboard::send()
{
	//if (m_caller) m_caller->keyboardEvent(this->input()->inputString());
	const std::string input = this->input()->inputString();

	m_history->add(input);
	if (m_caller) m_caller->keyboardEvent(input);
	this->hide();
}

void Keyboard::sendForGB(JNIEnv *pEnv, jobject thiz, jbyteArray str)
{
	std::string::size_type v8; // r0
	v8 = pEnv->functions->GetArrayLength(pEnv, (jarray)str);
	char* buffer = (char*)malloc(v8 + 1);
	jbyte* elements = pEnv->GetByteArrayElements(str, NULL);
	memcpy(buffer, elements, v8);
	buffer[v8] = 0;
	std::string input = std::string(buffer);
	free(buffer); // v1.24: vazava a cada mensagem enviada
	if (m_caller) m_caller->keyboardEvent(input);
	hide();
	pEnv->ReleaseByteArrayElements(str, elements, JNI_ABORT);
}

void Keyboard::activateEvent(bool active)
{
	if (active == false) this->hide();
}

/* KeyboardInput */
KeyboardInput::KeyboardInput()
{
	m_buttonTub = new Button("/", UISettings::fontSize());
	this->addChild(m_buttonTub);
	// v1.24: X fecha o teclado nativo sem enviar (antes so enviando,
	// nem que fosse vazio; em dialogo isso apagava o texto).
	m_buttonClose = new Button("X", UISettings::fontSize());
	this->addChild(m_buttonClose);
	m_buttonClose->setCallback([]()
							 {
								 if (pUI && pUI->keyboard()) pUI->keyboard()->hide();
							 }
	);
	m_buttonClose->setVisible(true);
	m_buttonPrev = new Button("<<", UISettings::fontSize());
	this->addChild(m_buttonPrev);
	m_buttonNext = new Button(">>", UISettings::fontSize());
	this->addChild(m_buttonNext);

	m_buttonPrev->setCallback([]()
							  {
								  std::string text = pUI->keyboard()->history()->prev();
								  pUI->keyboard()->input()->setInputString(text);
							  }
	);

	m_buttonNext->setCallback([]()
							  {
								  std::string text = pUI->keyboard()->history()->next();
								  pUI->keyboard()->input()->setInputString(text);
							  }
	);

	m_buttonTub->setCallback([]()
							 {
								 //std::string text = pUI->keyboard()->history()->prev();
								 pUI->keyboard()->input()->setInputString("/");
							 }
	);

	m_buttonPrev->setVisible(true);
	m_buttonNext->setVisible(true);
	m_buttonTub->setVisible(true);
}

void KeyboardInput::performLayout()
{
	Widget::performLayout();

	m_buttonClose->setPosition(
			ImVec2(width() - (m_buttonClose->width() + UISettings::padding() + m_buttonTub->width() + UISettings::padding() + m_buttonPrev->width()*2.3 + UISettings::padding()),
				   (height() - m_buttonClose->height()) / 2));
	m_buttonTub->setPosition(
			ImVec2(width() - (m_buttonTub->width() + UISettings::padding() + m_buttonPrev->width()*2.3 + UISettings::padding()),
				   (height() - m_buttonTub->height()) / 2));
	m_buttonPrev->setPosition(
			ImVec2(width() - (m_buttonPrev->width() + UISettings::padding() + m_buttonNext->width() + UISettings::padding()),
				   (height() - m_buttonPrev->height()) / 2));
	m_buttonNext->setPosition(
			ImVec2(width() - (m_buttonNext->width() + UISettings::padding()),
				   (height() - m_buttonNext->height()) / 2));
}

void KeyboardInput::addCharToInput(char value)
{
	// Teto do SA-MP: sem ele o tamanho uint8 do chat estourava e a
	// mensagem saia cortada/quebrada no servidor.
	if (m_input.size() >= 128) return;
	m_input += value;
	m_caption = Encoding::cp2utf(m_input);
}

void KeyboardInput::popCharFromInput()
{
	if (m_input.empty()) return;

	m_input.pop_back();
	m_caption = Encoding::cp2utf(m_input);
}

void KeyboardInput::draw(ImGuiRenderer* renderer)
{
	float divLinePosY = (absolutePosition().y + size().y) - UISettings::outlineSize();
	float font_sz = UISettings::fontSize();

	// v1.23 auditoria: texto longo passava por cima dos botoes / << >>
	// e saia da tela. Corta na area livre antes dos botoes.
	float textoMaxX = absolutePosition().x + width();
	if (m_buttonClose) textoMaxX = m_buttonClose->absolutePosition().x - 8.0f;
	else if (m_buttonTub) textoMaxX = m_buttonTub->absolutePosition().x - 8.0f;
	renderer->pushClipRect(absolutePosition(), ImVec2(textoMaxX, absolutePosition().y + height()), true);
	renderer->drawText(absolutePosition() + ImVec2(UISettings::padding(), (height() - font_sz) / 2),
					   ImColor(1.0f, 1.0f, 1.0f), m_caption, false, font_sz);
	renderer->popClipRect();

	renderer->drawLine(
			ImVec2(absolutePosition().x, divLinePosY),
			ImVec2(absolutePosition().x + size().x, divLinePosY),
			ImColor(0xF5, 0x91, 0x32), UISettings::outlineSize()
	);

	Widget::draw(renderer);
}

/* KeyboardLayout */

KeyboardLayout::KeyboardLayout()
		: Layout(Orientation::VERTICAL)
{
	// v1.23 auditoria: eram 5 fileiras e a 5a vazia comia 1/5 da altura
	// (teclas espremidas + faixa morta embaixo). Sao 4 fileiras reais.
	for (int i = 0; i < 4; i++)
	{
		m_rows[i] = new Row();
		this->addChild(m_rows[i]);
	}
	m_rows[4] = nullptr;
}

void KeyboardLayout::performLayout()
{
	Layout::performLayout();
}

/* KeyboardLayout::Row */

KeyboardLayout::Row::Row()
		: Layout(Orientation::HORIZONTAL)
{

}

KeyboardLayout::Row::Key* KeyboardLayout::Row::addKey(const std::string&  caption, char value)
{
	Key* key = new Key(caption, value);
	this->addChild(key);
	return key;
}

KeyboardLayout::Row::Key* KeyboardLayout::Row::addKey(ExtendedKey extended_key)
{
	Key* key = new Key(extended_key);
	this->addChild(key);
	return key;
}

/* KeyboardLayout::Row::Key */

KeyboardLayout::Row::Key::Key(const std::string& caption, char value)
		: Button(caption)
{
	m_extendedKey = ExtendedKey::NONE;
	m_value = value;
}

KeyboardLayout::Row::Key::Key(ExtendedKey extended_key)
		: Button("")
{
	switch (extended_key)
	{
		case ExtendedKey::NUM:
			this->setCaption(std::string("123"));
			break;
		case ExtendedKey::LANG_ENG:
			this->setCaption(std::string("ABC"));
			break;

		case ExtendedKey::LANG_RU:
			this->setCaption(std::string("PT")); // B7: era RUS, virou acentos PT-BR
	}

	m_extendedKey = extended_key;
}

void KeyboardLayout::Row::Key::draw(ImGuiRenderer* renderer)
{
	if (focused()) renderer->drawRect(absolutePosition(), absolutePosition() + size(), ImColor(0xF5, 0x91, 0x32), true);

	switch (m_extendedKey)
	{
		case ExtendedKey::SHIFT_ON:
			renderer->drawTriangle(
					ImVec2(absolutePosition().x + width() * 0.37f, absolutePosition().y + height() * 0.50f),
					ImVec2(absolutePosition().x + width() * 0.50f, absolutePosition().y + height() * 0.25f),
					ImVec2(absolutePosition().x + width() * 0.63f, absolutePosition().y + height() * 0.50f),
					ImColor(1.0f, 1.0f, 1.0f), true
			);
			renderer->drawRect(
					ImVec2(absolutePosition().x + width() * 0.44f, absolutePosition().y + height() * 0.50f - 1),
					ImVec2(absolutePosition().x + width() * 0.56f, absolutePosition().y + height() * 0.68f),
					ImColor(1.0f, 1.0f, 1.0f), true
			);
			break;

		case ExtendedKey::SHIFT_OFF:
			renderer->drawTriangle(
					ImVec2(absolutePosition().x + width() * 0.37f, absolutePosition().y + height() * 0.50f),
					ImVec2(absolutePosition().x + width() * 0.50f, absolutePosition().y + height() * 0.25f),
					ImVec2(absolutePosition().x + width() * 0.63f, absolutePosition().y + height() * 0.50f),
					ImColor(0xF5, 0x91, 0x32), true
			);
			renderer->drawRect(
					ImVec2(absolutePosition().x + width() * 0.44f, absolutePosition().y + height() * 0.50f - 1),
					ImVec2(absolutePosition().x + width() * 0.56f, absolutePosition().y + height() * 0.68f),
					ImColor(0xF5, 0x91, 0x32), true
			);
			break;

		case ExtendedKey::BACKSPACE:
			static ImVec2 points[5];
			points[0] = ImVec2(absolutePosition().x + width() * 0.35f, absolutePosition().y + height() * 0.50f);
			points[1] = ImVec2(absolutePosition().x + width() * 0.45f, absolutePosition().y + height() * 0.25f);
			points[2] = ImVec2(absolutePosition().x + width() * 0.65f, absolutePosition().y + height() * 0.25f);
			points[3] = ImVec2(absolutePosition().x + width() * 0.65f, absolutePosition().y + height() * 0.65f);
			points[4] = ImVec2(absolutePosition().x + width() * 0.45f, absolutePosition().y + height() * 0.65f);
			renderer->drawConvexPolyFilled(points, 5, ImColor(1.0f, 1.0f, 1.0f));
			break;

		case ExtendedKey::SPACE:
			renderer->drawRect(
					ImVec2(absolutePosition().x + width() * 0.07f, absolutePosition().y + height() * 0.35f),
					ImVec2(absolutePosition().x + width() * 0.93f, absolutePosition().y + height() * 0.65f),
					ImColor(1.0f, 1.0f, 1.0f), true
			);
			break;

		case ExtendedKey::SEND:
			renderer->drawTriangle(
					ImVec2(absolutePosition().x + width() * 0.3f, absolutePosition().y + height() * 0.25f),
					ImVec2(absolutePosition().x + width() * 0.3f, absolutePosition().y + height() * 0.75f),
					ImVec2(absolutePosition().x + width() * 0.7f, absolutePosition().y + height() * 0.50f),
					ImColor(1.0f, 1.0f, 1.0f), true
			);
			break;
	}

	Widget::draw(renderer);
}

void KeyboardLayout::Row::Key::touchPopEvent()
{
	Keyboard* keyboard = dynamic_cast<Keyboard*>(this->parent()->parent()->parent());

	switch (m_extendedKey)
	{
		case ExtendedKey::BACKSPACE:
			keyboard->input()->popCharFromInput();
			break;

		case ExtendedKey::SPACE:
			keyboard->input()->addCharToInput(' ');
			break;

		case ExtendedKey::SEND:
			keyboard->send();
			break;

		case ExtendedKey::SHIFT_ON:
			keyboard->changeCase(KeyCase::UPPER);
			break;

		case ExtendedKey::SHIFT_OFF:
			keyboard->changeCase(KeyCase::LOWER);
			break;

		case ExtendedKey::LANG_RU:
			keyboard->setActiveLayout(KeyboardLayout::Type::RU_LOWER);
			break;

		case ExtendedKey::LANG_ENG:
			keyboard->setActiveLayout(KeyboardLayout::Type::ENG_LOWER);
			break;

		case ExtendedKey::NUM:
			keyboard->setActiveLayout(KeyboardLayout::Type::NUM);
			break;

		case ExtendedKey::NONE:
			keyboard->input()->addCharToInput(m_value);
			break;
	}
}

/* KeyboardLayoutLowerENG */

KeyboardLayoutLowerENG::KeyboardLayoutLowerENG()
		: KeyboardLayout()
{

}

void KeyboardLayoutLowerENG::performLayout()
{
	// v1.23 auditoria: performLayout adicionava as teclas de novo a
	// cada chamada (20, 30... teclas por fileira). So monta uma vez.
	if (m_rows[0]->childCount() > 0) { KeyboardLayout::performLayout(); return; }
	m_rows[0]->setPadding(0.0f);
	m_rows[0]->setSpacing(0.0f);
	m_rows[0]->addKey(std::string ("q"), 'q');
	m_rows[0]->addKey(std::string ("w"), 'w');
	m_rows[0]->addKey(std::string ("e"), 'e');
	m_rows[0]->addKey(std::string ("r"), 'r');
	m_rows[0]->addKey(std::string ("t"), 't');
	m_rows[0]->addKey(std::string ("y"), 'y');
	m_rows[0]->addKey(std::string ("u"), 'u');
	m_rows[0]->addKey(std::string ("i"), 'i');
	m_rows[0]->addKey(std::string ("o"), 'o');
	m_rows[0]->addKey(std::string ("p"), 'p');

	ImVec2 keySize = ImVec2(width() / 10, UISettings::keyboardRowHeight());
	m_rows[1]->setPadding(0.0f); // B7: 10 teclas com ç/Ç, sem padding lateral
	m_rows[1]->setSpacing(0.0f);
	m_rows[1]->addKey(std::string ("a"), 'a');
	m_rows[1]->addKey(std::string ("s"), 's');
	m_rows[1]->addKey(std::string ("d"), 'd');
	m_rows[1]->addKey(std::string ("f"), 'f');
	m_rows[1]->addKey(std::string ("g"), 'g');
	m_rows[1]->addKey(std::string ("h"), 'h');
	m_rows[1]->addKey(std::string ("j"), 'j');
	m_rows[1]->addKey(std::string ("k"), 'k');
	m_rows[1]->addKey(std::string ("l"), 'l');
	m_rows[1]->addKey(std::string ("\xC3\xA7"), (char)0xE7); // ç (B7)

	m_rows[2]->setPadding(0.0f);
	m_rows[2]->setSpacing(0.0f);
	m_rows[2]->addKey(ExtendedKey::SHIFT_ON)->setFixedSize(ImVec2(keySize.x * 1.5f, 0.0f));
	m_rows[2]->addKey(std::string ("z"), 'z');
	m_rows[2]->addKey(std::string ("x"), 'x');
	m_rows[2]->addKey(std::string ("c"), 'c');
	m_rows[2]->addKey(std::string ("v"), 'v');
	m_rows[2]->addKey(std::string ("b"), 'b');
	m_rows[2]->addKey(std::string ("n"), 'n');
	m_rows[2]->addKey(std::string ("m"), 'm');
	m_rows[2]->addKey(ExtendedKey::BACKSPACE)->setFixedSize(ImVec2(keySize.x * 1.5f, 0.0f));

	m_rows[3]->setPadding(0.0f);
	m_rows[3]->setSpacing(0.0f);
	/*m_rows[4]->addKey(std::string ("/", '/')->setFixedSize(ImVec2(keySize.x * 1.5f, 0.0f));
	m_rows[4]->addKey(ExtendedKey::NUM);
	m_rows[4]->addKey(ExtendedKey::LANG_RU);*/
	m_rows[3]->addKey(ExtendedKey::NUM);
	m_rows[3]->addKey(ExtendedKey::LANG_ENG);
	m_rows[3]->addKey(ExtendedKey::LANG_RU);
	m_rows[3]->addKey(ExtendedKey::SPACE)->setFixedSize(ImVec2(keySize.x * 3, 0.0f));
	m_rows[3]->addKey(std::string ("/"), '/');
	m_rows[3]->addKey(std::string ("?"), '?');
	m_rows[3]->addKey(std::string ("."), '.');
	m_rows[3]->addKey(ExtendedKey::SEND)->setFixedSize(ImVec2(keySize.x * 1.5f, 0.0f));

	KeyboardLayout::performLayout();
}

/* KeyboardLayoutUpperENG */

KeyboardLayoutUpperENG::KeyboardLayoutUpperENG()
		: KeyboardLayout()
{

}

void KeyboardLayoutUpperENG::performLayout()
{
	// v1.23 auditoria: performLayout adicionava as teclas de novo a
	// cada chamada (20, 30... teclas por fileira). So monta uma vez.
	if (m_rows[0]->childCount() > 0) { KeyboardLayout::performLayout(); return; }
	m_rows[0]->setPadding(0.0f);
	m_rows[0]->setSpacing(0.0f);
	m_rows[0]->addKey(std::string ("Q"), 'Q');
	m_rows[0]->addKey(std::string ("W"), 'W');
	m_rows[0]->addKey(std::string ("E"), 'E');
	m_rows[0]->addKey(std::string ("R"), 'R');
	m_rows[0]->addKey(std::string ("T"), 'T');
	m_rows[0]->addKey(std::string ("Y"), 'Y');
	m_rows[0]->addKey(std::string ("U"), 'U');
	m_rows[0]->addKey(std::string ("I"), 'I');
	m_rows[0]->addKey(std::string ("O"), 'O');
	m_rows[0]->addKey(std::string ("P"), 'P');

	ImVec2 keySize = ImVec2(width() / 10, UISettings::keyboardRowHeight());
	m_rows[1]->setPadding(0.0f); // B7: 10 teclas com ç/Ç, sem padding lateral
	m_rows[1]->setSpacing(0.0f);
	m_rows[1]->addKey(std::string ("A"), 'A');
	m_rows[1]->addKey(std::string ("S"), 'S');
	m_rows[1]->addKey(std::string ("D"), 'D');
	m_rows[1]->addKey(std::string ("F"), 'F');
	m_rows[1]->addKey(std::string ("G"), 'G');
	m_rows[1]->addKey(std::string ("H"), 'H');
	m_rows[1]->addKey(std::string ("J"), 'J');
	m_rows[1]->addKey(std::string ("K"), 'K');
	m_rows[1]->addKey(std::string ("L"), 'L');
	m_rows[1]->addKey(std::string ("\xC3\x87"), (char)0xC7); // Ç (B7)

	m_rows[2]->setPadding(0.0f);
	m_rows[2]->setSpacing(0.0f);
	m_rows[2]->addKey(ExtendedKey::SHIFT_OFF)->setFixedSize(ImVec2(keySize.x * 1.5f, 0.0f));
	m_rows[2]->addKey(std::string ("Z"), 'Z');
	m_rows[2]->addKey(std::string ("X"), 'X');
	m_rows[2]->addKey(std::string ("C"), 'C');
	m_rows[2]->addKey(std::string ("V"), 'V');
	m_rows[2]->addKey(std::string ("B"), 'B');
	m_rows[2]->addKey(std::string ("N"), 'N');
	m_rows[2]->addKey(std::string ("M"), 'M');
	m_rows[2]->addKey(ExtendedKey::BACKSPACE)->setFixedSize(ImVec2(keySize.x * 1.5f, 0.0f));

	m_rows[3]->setPadding(0.0f);
	m_rows[3]->setSpacing(0.0f);
	m_rows[3]->addKey(ExtendedKey::NUM);//m_rows[4]->addKey(std::string ("/", '/')->setFixedSize(ImVec2(keySize.x * 1.5f, 0.0f));
	m_rows[3]->addKey(ExtendedKey::LANG_ENG);
	m_rows[3]->addKey(ExtendedKey::LANG_RU);
	m_rows[3]->addKey(ExtendedKey::SPACE)->setFixedSize(ImVec2(keySize.x * 3, 0.0f));
	m_rows[3]->addKey(std::string ("/"), '/');//m_rows[4]->addKey(std::string (",", ',');
	m_rows[3]->addKey(std::string ("?"), '?');
	m_rows[3]->addKey(std::string ("."), '.');
	m_rows[3]->addKey(ExtendedKey::SEND)->setFixedSize(ImVec2(keySize.x * 1.5f, 0.0f));

	KeyboardLayout::performLayout();
}

/* KeyboardLayoutLowerRU */

KeyboardLayoutLowerRU::KeyboardLayoutLowerRU()
		: KeyboardLayout()
{

}

void KeyboardLayoutLowerRU::performLayout()
{
	// v1.23 auditoria: performLayout adicionava as teclas de novo a
	// cada chamada (20, 30... teclas por fileira). So monta uma vez.
	if (m_rows[0]->childCount() > 0) { KeyboardLayout::performLayout(); return; }
	// B7: layout PT-BR de acentos (antes era russo). Valor da tecla =
	// byte latin-1/cp1252, que e o que o servidor SA-MP entende.
	m_rows[0]->setPadding(0.0f);
	m_rows[0]->setSpacing(0.0f);
	m_rows[0]->addKey(std::string("á"), (char)0xE1);
	m_rows[0]->addKey(std::string("à"), (char)0xE0);
	m_rows[0]->addKey(std::string("â"), (char)0xE2);
	m_rows[0]->addKey(std::string("ã"), (char)0xE3);
	m_rows[0]->addKey(std::string("é"), (char)0xE9);
	m_rows[0]->addKey(std::string("ê"), (char)0xEA);
	m_rows[0]->addKey(std::string("í"), (char)0xED);
	m_rows[0]->addKey(std::string("ó"), (char)0xF3);
	m_rows[0]->addKey(std::string("ô"), (char)0xF4);
	m_rows[0]->addKey(std::string("õ"), (char)0xF5);
	m_rows[1]->setPadding(0.0f);
	m_rows[1]->setSpacing(0.0f);
	m_rows[1]->addKey(std::string("ú"), (char)0xFA);
	m_rows[1]->addKey(std::string("ç"), (char)0xE7);
	m_rows[1]->addKey(std::string("ü"), (char)0xFC);
	m_rows[1]->addKey(std::string("ñ"), (char)0xF1);
	m_rows[1]->addKey(std::string("ä"), (char)0xE4);
	m_rows[1]->addKey(std::string("ë"), (char)0xEB);
	m_rows[1]->addKey(std::string("ï"), (char)0xEF);
	m_rows[1]->addKey(std::string("ö"), (char)0xF6);
	m_rows[1]->addKey(std::string("ù"), (char)0xF9);
	m_rows[1]->addKey(std::string("ì"), (char)0xEC);
	m_rows[2]->setPadding(0.0f);
	m_rows[2]->setSpacing(0.0f);
	ImVec2 keySize = ImVec2(width() / 10, UISettings::keyboardRowHeight());
	m_rows[2]->addKey(ExtendedKey::SHIFT_ON)->setFixedSize(ImVec2(keySize.x * 1.5f, 0.0f));
	m_rows[2]->addKey(std::string("ò"), (char)0xF2);
	m_rows[2]->addKey(std::string("è"), (char)0xE8);
	m_rows[2]->addKey(std::string("ý"), (char)0xFD);
	m_rows[2]->addKey(std::string("ÿ"), (char)0xFF);
	m_rows[2]->addKey(std::string("º"), (char)0xBA);
	m_rows[2]->addKey(std::string("ª"), (char)0xAA);
	m_rows[2]->addKey(std::string("°"), (char)0xB0);
	m_rows[2]->addKey(ExtendedKey::BACKSPACE)->setFixedSize(ImVec2(keySize.x * 1.5f, 0.0f));
	m_rows[3]->setPadding(0.0f);
	m_rows[3]->setSpacing(0.0f);
	m_rows[3]->addKey(ExtendedKey::NUM);
	m_rows[3]->addKey(ExtendedKey::LANG_ENG);
	m_rows[3]->addKey(ExtendedKey::LANG_RU);
	m_rows[3]->addKey(ExtendedKey::SPACE)->setFixedSize(ImVec2((width() / 10) * 3, 0.0f));
	m_rows[3]->addKey(std::string(","), ',');
	m_rows[3]->addKey(std::string("!"), '!');
	m_rows[3]->addKey(std::string("."), '.');
	m_rows[3]->addKey(ExtendedKey::SEND)->setFixedSize(ImVec2((width() / 10) * 1.5f, 0.0f));

	KeyboardLayout::performLayout();
}

/* KeyboardLayoutUpperRU*/

KeyboardLayoutUpperRU::KeyboardLayoutUpperRU()
		: KeyboardLayout()
{

}

void KeyboardLayoutUpperRU::performLayout()
{
	// v1.23 auditoria: performLayout adicionava as teclas de novo a
	// cada chamada (20, 30... teclas por fileira). So monta uma vez.
	if (m_rows[0]->childCount() > 0) { KeyboardLayout::performLayout(); return; }
	// B7: layout PT-BR de acentos (antes era russo). Valor da tecla =
	// byte latin-1/cp1252, que e o que o servidor SA-MP entende.
	m_rows[0]->setPadding(0.0f);
	m_rows[0]->setSpacing(0.0f);
	m_rows[0]->addKey(std::string("Á"), (char)0xC1);
	m_rows[0]->addKey(std::string("À"), (char)0xC0);
	m_rows[0]->addKey(std::string("Â"), (char)0xC2);
	m_rows[0]->addKey(std::string("Ã"), (char)0xC3);
	m_rows[0]->addKey(std::string("É"), (char)0xC9);
	m_rows[0]->addKey(std::string("Ê"), (char)0xCA);
	m_rows[0]->addKey(std::string("Í"), (char)0xCD);
	m_rows[0]->addKey(std::string("Ó"), (char)0xD3);
	m_rows[0]->addKey(std::string("Ô"), (char)0xD4);
	m_rows[0]->addKey(std::string("Õ"), (char)0xD5);
	m_rows[1]->setPadding(0.0f);
	m_rows[1]->setSpacing(0.0f);
	m_rows[1]->addKey(std::string("Ú"), (char)0xDA);
	m_rows[1]->addKey(std::string("Ç"), (char)0xC7);
	m_rows[1]->addKey(std::string("Ü"), (char)0xDC);
	m_rows[1]->addKey(std::string("Ñ"), (char)0xD1);
	m_rows[1]->addKey(std::string("Ä"), (char)0xC4);
	m_rows[1]->addKey(std::string("Ë"), (char)0xCB);
	m_rows[1]->addKey(std::string("Ï"), (char)0xCF);
	m_rows[1]->addKey(std::string("Ö"), (char)0xD6);
	m_rows[1]->addKey(std::string("Ù"), (char)0xD9);
	m_rows[1]->addKey(std::string("Ì"), (char)0xCC);
	m_rows[2]->setPadding(0.0f);
	m_rows[2]->setSpacing(0.0f);
	ImVec2 keySize = ImVec2(width() / 10, UISettings::keyboardRowHeight());
	m_rows[2]->addKey(ExtendedKey::SHIFT_OFF)->setFixedSize(ImVec2(keySize.x * 1.5f, 0.0f));
	m_rows[2]->addKey(std::string("Ò"), (char)0xD2);
	m_rows[2]->addKey(std::string("È"), (char)0xC8);
	m_rows[2]->addKey(std::string("Ý"), (char)0xDD);
	m_rows[2]->addKey(std::string("º"), (char)0xBA);
	m_rows[2]->addKey(std::string("ª"), (char)0xAA);
	m_rows[2]->addKey(std::string("°"), (char)0xB0);
	m_rows[2]->addKey(std::string("§"), (char)0xA7);
	m_rows[2]->addKey(ExtendedKey::BACKSPACE)->setFixedSize(ImVec2(keySize.x * 1.5f, 0.0f));
	m_rows[3]->setPadding(0.0f);
	m_rows[3]->setSpacing(0.0f);
	m_rows[3]->addKey(ExtendedKey::NUM);
	m_rows[3]->addKey(ExtendedKey::LANG_ENG);
	m_rows[3]->addKey(ExtendedKey::LANG_RU);
	m_rows[3]->addKey(ExtendedKey::SPACE)->setFixedSize(ImVec2((width() / 10) * 3, 0.0f));
	m_rows[3]->addKey(std::string(","), ',');
	m_rows[3]->addKey(std::string("!"), '!');
	m_rows[3]->addKey(std::string("."), '.');
	m_rows[3]->addKey(ExtendedKey::SEND)->setFixedSize(ImVec2((width() / 10) * 1.5f, 0.0f));

	KeyboardLayout::performLayout();
}

/* KeyboardLayoutNUM */

KeyboardLayoutNUM::KeyboardLayoutNUM()
		: KeyboardLayout()
{

}

void KeyboardLayoutNUM::performLayout()
{
	// v1.23 auditoria: performLayout adicionava as teclas de novo a
	// cada chamada (20, 30... teclas por fileira). So monta uma vez.
	if (m_rows[0]->childCount() > 0) { KeyboardLayout::performLayout(); return; }
	m_rows[0]->setPadding(0.0f);
	m_rows[0]->setSpacing(0.0f);
	m_rows[0]->addKey(std::string ("1"), '1');
	m_rows[0]->addKey(std::string ("2"), '2');
	m_rows[0]->addKey(std::string ("3"), '3');
	m_rows[0]->addKey(std::string ("4"), '4');
	m_rows[0]->addKey(std::string ("5"), '5');
	m_rows[0]->addKey(std::string ("6"), '6');
	m_rows[0]->addKey(std::string ("7"), '7');
	m_rows[0]->addKey(std::string ("8"), '8');
	m_rows[0]->addKey(std::string ("9"), '9');
	m_rows[0]->addKey(std::string ("0"), '0');

	m_rows[1]->setPadding(0.0f);
	m_rows[1]->setSpacing(0.0f);
	m_rows[1]->addKey(std::string ("@"), '@');
	m_rows[1]->addKey(std::string ("#"), '#');
	m_rows[1]->addKey(std::string ("$"), '$');
	m_rows[1]->addKey(std::string ("%"), '%');
	m_rows[1]->addKey(std::string ("\""), '\"');
	m_rows[1]->addKey(std::string ("*"), '*');
	m_rows[1]->addKey(std::string ("("), '(');
	m_rows[1]->addKey(std::string (")"), ')');
	m_rows[1]->addKey(std::string ("-"), '-');
	m_rows[1]->addKey(std::string ("_"), '_');

	m_rows[2]->setPadding(0.0f);
	m_rows[2]->setSpacing(0.0f);
	m_rows[2]->addKey(std::string ("."), '.');
	m_rows[2]->addKey(std::string (":"), ':');
	m_rows[2]->addKey(std::string (";"), ';');
	m_rows[2]->addKey(std::string ("+"), '+');
	m_rows[2]->addKey(std::string ("="), '=');
	m_rows[2]->addKey(std::string ("<"), '<');
	m_rows[2]->addKey(std::string (">"), '>');
	m_rows[2]->addKey(std::string ("["), '[');
	m_rows[2]->addKey(std::string ("]"), ']');
	m_rows[2]->addKey(ExtendedKey::BACKSPACE);

	ImVec2 keySize = ImVec2(width() / 10, UISettings::keyboardRowHeight());

	m_rows[3]->setPadding(0.0f);
	m_rows[3]->setSpacing(0.0f);
	//m_rows[4]->addKey(std::string ("/", '/');
	//m_rows[4]->addKey(ExtendedKey::LANG_ENG);
	//m_rows[4]->addKey(std::string (",", ',');
	m_rows[3]->addKey(ExtendedKey::NUM);
	m_rows[3]->addKey(ExtendedKey::LANG_ENG);
	m_rows[3]->addKey(ExtendedKey::LANG_RU);
	m_rows[3]->addKey(ExtendedKey::SPACE)->setFixedSize(ImVec2(keySize.x * 4, 0.0f));
	m_rows[3]->addKey(std::string ("/"), '/');//m_rows[4]->addKey(std::string ("?", '?');
	m_rows[3]->addKey(std::string ("?"), '?');
	m_rows[3]->addKey(std::string ("!"), '!');
	m_rows[3]->addKey(ExtendedKey::SEND);

	KeyboardLayout::performLayout();
}

KeyboardHistory::KeyboardHistory()
{
	m_index = 0;
	m_count = 0;
	m_vMessages.resize(KEYBOARD_MAX_HISTORY_MESSAGES);
}

void KeyboardHistory::add(const std::string& input)
{
	for (int i = KEYBOARD_MAX_HISTORY_MESSAGES - 2; i > 0; i--)
	{
		std::string str = m_vMessages[i];
		m_vMessages[i] = m_vMessages[i - 1];
		m_vMessages[i - 1] = str;
	}

	m_vMessages[0] = input;
	if (m_count < KEYBOARD_MAX_HISTORY_MESSAGES) m_count++;
}

void KeyboardHistory::reset()
{
	m_index = 0;
}

const std::string KeyboardHistory::next()
{
	if (m_count == 0) return "";

	std::string str = m_vMessages[m_index];

	if (m_index < m_count - 1) m_index++;
	return str;
}

const std::string KeyboardHistory::prev()
{
	if (m_count == 0) return "";

	std::string str = m_vMessages[m_index];
	if (m_index > 0) m_index--;
	return str;
}
#include "encoding.h"

constexpr Encoding::Letter Encoding::m_letters[];

std::string Encoding::cp2utf(const std::string& s)
{
	int c, i;
	int len = s.size();
	std::string ns;
	for (i = 0; i < len; i++) 
	{
		c = s[i];
		char buf[4];
		char in[2] = { 0, 0 };
		*in = c;
		convert_windows1251_to_utf8(buf, in, strlen(in));
		ns += std::string(buf);
	}
	return ns;
}

std::string Encoding::utf2cp(const std::string& s)
{
	size_t len = s.size();
	const char* buff = s.c_str();
	char* output = new char[len];
	convert_utf8_to_windows1251(buff, output, len);
	std::string ns(output);
	return ns;
}

bool Encoding::convert_utf8_to_windows1251(const char* utf8, char* windows1251, size_t n)
{
	int i = 0;
	int j = 0;
	for (; i < (int)n && utf8[i] != 0; ++i) {
		char prefix = utf8[i];
		char suffix = utf8[i + 1];
		if ((prefix & 0x80) == 0) {
			windows1251[j] = (char)prefix;
			++j;
		}
		else if ((~prefix) & 0x20) {
			int first5bit = prefix & 0x1F;
			first5bit <<= 6;
			int sec6bit = suffix & 0x3F;
			int unicode_char = first5bit + sec6bit;

			if (unicode_char >= 0x410 && unicode_char <= 0x44F) {
				windows1251[j] = (char)(unicode_char - 0x350);
			}
			else if (unicode_char >= 0x80 && unicode_char <= 0xFF) {
				windows1251[j] = (char)(unicode_char);
			}
			else if (unicode_char >= 0x402 && unicode_char <= 0x403) {
				windows1251[j] = (char)(unicode_char - 0x382);
			}
			else {
				int count = sizeof(m_letters) / sizeof(Letter);
				for (int k = 0; k < count; ++k) {
					if (unicode_char == m_letters[k].unicode) {
						windows1251[j] = m_letters[k].win1251;
						goto NEXT_LETTER;
					}
				}
				// can't convert this char
				return false;
			}
		NEXT_LETTER:
			++i;
			++j;
		}
		else {
			// can't convert this chars
			return false;
		}
	}
	windows1251[j] = 0;
	return true;
}

void Encoding::convert_windows1251_to_utf8(char* windows1251, const char* utf8, unsigned int len)
{
	static const int table[128] = 
    {                    
        // 80
        0x82D0,     0x83D0,     0x9A80E2,   0x93D1,     0x9E80E2,   0xA680E2,   0xA080E2,   0xA180E2,
        0xAC82E2,   0xB080E2,   0x89D0,     0xB980E2,   0x8AD0,     0x8CD0,     0x8BD0,     0x8FD0,
        // 90
        0x92D1,     0x9880E2,   0x9980E2,   0x9C80E2,   0x9D80E2,   0xA280E2,   0x9380E2,   0x9480E2,
        0,          0xA284E2,   0x99D1,     0xBA80E2,   0x9AD1,     0x9CD1,     0x9BD1,     0x9FD1,
        // A0-BF: latin-1 (B7: servidor PT-BR; antes era cirilico cp1251
        // e acento virava letra russa / "?")
        0xA0C2,     0xA1C2,     0xA2C2,     0xA3C2,     0xA4C2,     0xA5C2,     0xA6C2,     0xA7C2,
        0xA8C2,     0xA9C2,     0xAAC2,     0xABC2,     0xACC2,     0xADC2,     0xAEC2,     0xAFC2,
        0xB0C2,     0xB1C2,     0xB2C2,     0xB3C2,     0xB4C2,     0xB5C2,     0xB6C2,     0xB7C2,
        0xB8C2,     0xB9C2,     0xBAC2,     0xBBC2,     0xBCC2,     0xBDC2,     0xBEC2,     0xBFC2,
        // C0-FF: latin-1 (À-ÿ: á à â ã é ê í ó ô õ ú ç ...)
        0x80C3,     0x81C3,     0x82C3,     0x83C3,     0x84C3,     0x85C3,     0x86C3,     0x87C3,
        0x88C3,     0x89C3,     0x8AC3,     0x8BC3,     0x8CC3,     0x8DC3,     0x8EC3,     0x8FC3,
        0x90C3,     0x91C3,     0x92C3,     0x93C3,     0x94C3,     0x95C3,     0x96C3,     0x97C3,
        0x98C3,     0x99C3,     0x9AC3,     0x9BC3,     0x9CC3,     0x9DC3,     0x9EC3,     0x9FC3,
        0xA0C3,     0xA1C3,     0xA2C3,     0xA3C3,     0xA4C3,     0xA5C3,     0xA6C3,     0xA7C3,
        0xA8C3,     0xA9C3,     0xAAC3,     0xABC3,     0xACC3,     0xADC3,     0xAEC3,     0xAFC3,
        0xB0C3,     0xB1C3,     0xB2C3,     0xB3C3,     0xB4C3,     0xB5C3,     0xB6C3,     0xB7C3,
        0xB8C3,     0xB9C3,     0xBAC3,     0xBBC3,     0xBCC3,     0xBDC3,     0xBEC3,     0xBFC3
    };

	int count = 0;

	while (*utf8)
	{
		if(len && (count >= len)) break;

		if (*utf8 & 0x80)
		{
			int v = table[(int)(0x7f & *utf8++)];
			if (!v) continue;
			*windows1251++ = (char)v;
			*windows1251++ = (char)(v >> 8);
			if (v >>= 16) {
				*windows1251++ = (char)v;
			}
		}
		else
		{
			*windows1251++ = *utf8++;
		}

		count++;
	}

	*windows1251 = 0;
}
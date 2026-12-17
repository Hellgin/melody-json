package com.distantmelody.library.json;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class J
{
	static final int ARRAY = 0;
	static final int MAP = 1;

	/**
	 * How deeply objects and arrays may nest in parsed text. Deeper text fails to parse instead of overflowing the stack:
	 * parsing and writing the deepest text fits in half of a thread's default stack.
	 */
	public static final int MAX_DEPTH = 500;
	/** The most characters a number in parsed text may have. */
	public static final int MAX_NUMBER_LENGTH = 1000;
	/** The largest scale, either sign, of a number in parsed text: 1e999999999 is short, but getInt() on it would not finish. */
	public static final int MAX_NUMBER_SCALE = 1000;
	
	int type;
	
	ArrayList<Object> arrayValues;
	Map<String,J> mapValues;
	private boolean arrayHint;
	
	private J()
	{
		
	}
	
	private J(boolean map, Object... d)
	{
		if (map)
		{
			type = MAP;
			mapValues = new LinkedHashMap<String,J>();
			for (int i = 0; i < d.length;i+=2)
			{
				Object v = d[i+1];
				if (!(v instanceof J))
				{
					v = new J(false,v);
				}
				else if (((J)v).isMap())
				{
					v = new J(false,v);
				}
				mapValues.put((String)d[i], (J)v);
			}
		}
		else
		{
			type = ARRAY;
			arrayValues = new ArrayList<Object>();
			if (d == null)
			{
				arrayValues.add(null);
			}
			else
			{
				for (Object o:d)
				{
					if (o != null && o.getClass().isArray())
					{
						int length =  Array.getLength(o);
						for (int i = 0; i < length;i++)
						{
							arrayValues.add(Array.get(o, i));
						}
						arrayHint = true;
					}
					else if (o != null && o instanceof List) 
					{
						for (Object o2 : (List<?>) o) 
						{
							arrayValues.add(o2);
				        }
						arrayHint = true;
				    }
					else
					{
						arrayValues.add(o);
					}
				}
			}
		}
	}
	
	public static J A(Object... d){	J ret = new J(false,d); ret.arrayHint = true;return ret;}
	private static J A_INTERNAL(Object... d){return new J(false,d);}
	public static J M(Object... d){return new J(true,d);}
	
	/**
	 * Parses JSON text. It takes time in proportion to the length of the text, and fails with a RuntimeException on text
	 * that is not JSON or goes past MAX_DEPTH, MAX_NUMBER_LENGTH or MAX_NUMBER_SCALE. Besides JSON it reads what earlier
	 * versions did: values separated by commas without brackets around them at the top, a comma before a closing bracket,
	 * true, false and null in any case, a number with a leading + or . (as BigDecimal reads it), and raw control
	 * characters in a string.
	 */
	public static J fromString(String s)
	{
		return new Parser(s).document();
	}

	private static J parsedArray(ArrayList<Object> values, boolean hint)
	{
		J j = new J();
		j.type = ARRAY;
		j.arrayValues = values;
		j.arrayHint = hint;
		return j;
	}

	private static J parsedMap(Map<String,J> members)
	{
		J j = new J();
		j.type = MAP;
		j.mapValues = members;
		return j;
	}

	private static final class Parser
	{
		private final String text;
		private int pos;
		private int depth;

		Parser(String text)
		{
			this.text = text;
		}

		J document()
		{
			skipWhitespace();
			if (atEnd())
			{
				throw fail("the text is empty");
			}
			J ret;
			char c = text.charAt(pos);
			if (c == '{')
			{
				ret = object();
			}
			else if (c == '[')
			{
				ret = array();
			}
			else
			{
				ArrayList<Object> values = new ArrayList<Object>();
				do
				{
					values.add(element());
					skipWhitespace();
				}
				while (!atEnd() && comma() && !atEnd());
				ret = parsedArray(values, false);
			}
			skipWhitespace();
			if (!atEnd())
			{
				throw fail("unexpected text after the value");
			}
			return ret;
		}

		/** An element of an array: an object is the J of the object itself. */
		private Object element()
		{
			if (atEnd())
			{
				throw fail("a value is missing");
			}
			char c = text.charAt(pos);
			if (c == '{')
			{
				return object();
			}
			if (c == '[')
			{
				return array();
			}
			if (c == '"')
			{
				return string();
			}
			return literal();
		}

		/** A member's value: always an array, so an object is wrapped in one, as J.put does. */
		private J memberValue()
		{
			if (!atEnd() && text.charAt(pos) == '[')
			{
				return array();
			}
			ArrayList<Object> value = new ArrayList<Object>(1);
			value.add(element());
			return parsedArray(value, false);
		}

		private J array()
		{
			enter();
			ArrayList<Object> values = new ArrayList<Object>();
			skipWhitespace();
			while (!closes(']'))
			{
				values.add(element());
				skipWhitespace();
				if (closes(']'))
				{
					break;
				}
				expect(',');
				skipWhitespace();
			}
			depth--;
			return parsedArray(values, true);
		}

		private J object()
		{
			enter();
			Map<String,J> members = new LinkedHashMap<String,J>();
			skipWhitespace();
			while (!closes('}'))
			{
				if (atEnd() || text.charAt(pos) != '"')
				{
					throw fail("a member name in quotes is missing");
				}
				String key = string();
				skipWhitespace();
				expect(':');
				skipWhitespace();
				members.put(key, memberValue());
				skipWhitespace();
				if (closes('}'))
				{
					break;
				}
				expect(',');
				skipWhitespace();
			}
			depth--;
			return parsedMap(members);
		}

		/** Steps over the opening bracket at pos. */
		private void enter()
		{
			if (++depth > MAX_DEPTH)
			{
				throw fail("objects and arrays nest deeper than " + MAX_DEPTH);
			}
			pos++;
		}

		/** Steps over the closing bracket when it is next; fails when the text ends first. */
		private boolean closes(char bracket)
		{
			if (atEnd())
			{
				throw fail("'" + bracket + "' is missing");
			}
			if (text.charAt(pos) == bracket)
			{
				pos++;
				return true;
			}
			return false;
		}

		/** Steps over the comma between top level values, and the whitespace after it. */
		private boolean comma()
		{
			expect(',');
			skipWhitespace();
			return true;
		}

		private void expect(char c)
		{
			if (atEnd() || text.charAt(pos) != c)
			{
				throw fail("'" + c + "' expected");
			}
			pos++;
		}

		private String string()
		{
			int start = ++pos;
			StringBuilder out = null;
			while (true)
			{
				if (atEnd())
				{
					throw fail("a string is not closed");
				}
				char c = text.charAt(pos);
				if (c == '"')
				{
					String ret = out == null ? text.substring(start, pos) : out.append(text, start, pos).toString();
					pos++;
					return ret;
				}
				if (c != '\\')
				{
					pos++;
					continue;
				}
				if (out == null)
				{
					out = new StringBuilder();
				}
				out.append(text, start, pos);
				pos++;
				if (atEnd())
				{
					throw fail("a string is not closed");
				}
				char n = text.charAt(pos++);
				switch (n)
				{
					case '"':
					case '\\':
					case '/':
						out.append(n);
						break;
					case 'b':
						out.append('\b');
						break;
					case 'f':
						out.append('\f');
						break;
					case 'n':
						out.append('\n');
						break;
					case 'r':
						out.append('\r');
						break;
					case 't':
						out.append('\t');
						break;
					case 'u':
						out.append(unicodeEscape());
						break;
					default:
						pos--;
						throw fail("'\\" + n + "' is not an escape");
				}
				start = pos;
			}
		}

		/** The character of the 4 hex digits after a backslash and u. */
		private char unicodeEscape()
		{
			if (pos + 4 > text.length())
			{
				throw fail("a \\u escape needs 4 hex digits");
			}
			int code = 0;
			for (int i = 0; i < 4; i++)
			{
				char c = text.charAt(pos + i);
				int digit;
				if (c >= '0' && c <= '9')
				{
					digit = c - '0';
				}
				else if (c >= 'a' && c <= 'f')
				{
					digit = c - 'a' + 10;
				}
				else if (c >= 'A' && c <= 'F')
				{
					digit = c - 'A' + 10;
				}
				else
				{
					throw fail("a \\u escape needs 4 hex digits");
				}
				code = code * 16 + digit;
			}
			pos += 4;
			return (char) code;
		}

		/** true, false, null or a number. */
		private Object literal()
		{
			int start = pos;
			while (!atEnd() && !endsLiteral(text.charAt(pos)))
			{
				pos++;
			}
			String token = text.substring(start, pos);
			if (token.isEmpty())
			{
				throw fail("a value is missing");
			}
			String word = token.toLowerCase(Locale.ROOT);
			if (word.equals("true") || word.equals("false"))
			{
				return Boolean.valueOf(word);
			}
			if (word.equals("null"))
			{
				return null;
			}
			if (token.length() > MAX_NUMBER_LENGTH)
			{
				throw fail("a number is longer than " + MAX_NUMBER_LENGTH + " characters", start);
			}
			for (int i = 0; i < token.length(); i++)
			{
				char c = token.charAt(i);
				if ((c < '0' || c > '9') && c != '-' && c != '+' && c != '.' && c != 'e' && c != 'E')
				{
					throw fail("'" + token + "' is not a value", start);
				}
			}
			BigDecimal number;
			try
			{
				number = new BigDecimal(token);
			}
			catch (NumberFormatException e)
			{
				throw fail("'" + token + "' is not a number", start);
			}
			if (Math.abs((long) number.scale()) > MAX_NUMBER_SCALE)
			{
				throw fail("the exponent of a number is out of range", start);
			}
			return number;
		}

		private static boolean endsLiteral(char c)
		{
			return c == ',' || c == ']' || c == '}' || c == ':' || c == '"' || c == '{' || c == '[' || isWhitespace(c);
		}

		private static boolean isWhitespace(char c)
		{
			return c == ' ' || c == '\n' || c == '\r' || c == '\t';
		}

		private void skipWhitespace()
		{
			while (!atEnd() && isWhitespace(text.charAt(pos)))
			{
				pos++;
			}
		}

		private boolean atEnd()
		{
			return pos >= text.length();
		}

		private RuntimeException fail(String reason)
		{
			return fail(reason, pos);
		}

		private RuntimeException fail(String reason, int at)
		{
			return new RuntimeException("failed to parse JSON at character " + at + ": " + reason);
		}
	}
	
	/**
	 * The top level parts of the inside of an object or array, split at its commas.
	 *
	 * @deprecated fromString no longer uses it, and it takes time in proportion to the square of the length of the text.
	 */
	@Deprecated
	public static ArrayList<String> getElements(String r) 
	{
		ArrayList<String> ret = new ArrayList<String>();
		
		int level = 0;
		boolean inString = false;
		int count = 0;
		while (r.length() > 0)
		{
			if (r.charAt(count) == '"' && !escaped(r, count))
			{
				inString = !inString;
			}
			if (!inString && (r.charAt(count) == '{' ||  r.charAt(count) == '['))
			{
				level++;
			}
			if (!inString && (r.charAt(count) == '}' ||  r.charAt(count) == ']'))
			{
				level--;
			}
			if (!inString && level == 0 && (r.charAt(count) == ',' || count == r.length()-1))
			{
				int take = count;
				if (count == r.length()-1)
				{
					take++;
				}
				String s = r.substring(0,take);
				ret.add(s);

				r = r.substring(count+1);
				count = 0;
			}
			else
			{
				count++;
			}
		}
		return ret;
	}

	public String toString()
	{
		StringBuilder out = new StringBuilder();
		appendTo(out);
		return out.toString();
	}

	private void appendTo(StringBuilder out)
	{
		if (type == ARRAY)
		{
			int start = out.length();
			boolean brackets = arrayValues.size() > 1 || arrayHint;
			if (brackets)
			{
				out.append('[');
			}
			for (int i = 0; i < arrayValues.size(); i++)
			{
				if (i > 0)
				{
					out.append(',');
				}
				Object e = arrayValues.get(i);
				if (e instanceof String)
				{
					out.append('"').append(escape((String) e)).append('"');
				}
				else if (e instanceof J)
				{
					((J) e).appendTo(out);
				}
				else
				{
					out.append(e);
				}
			}
			if (brackets)
			{
				out.append(']');
			}
			if (out.length() == start)
			{
				out.append("[]");
			}
		}
		else//type == MAP
		{
			out.append('{');
			boolean first = true;
			for (Map.Entry<String,J> member : mapValues.entrySet())
			{
				if (!first)
				{
					out.append(',');
				}
				first = false;
				out.append('"').append(escape(member.getKey())).append("\":");
				member.getValue().appendTo(out);
			}
			out.append('}');
		}
	}
	
	public Object[] values()
	{
		/*
		if (type == ARRAY)
		{
			return arrayValues.toArray();
		}
		else//type == map
		{
			return mapValues.values().toArray();
		}
		*/
		return arrayValues.toArray();
	}
	public J[] valuesj()
	{
		//TODO why not just return (J[])values()? check later; 
		Object[] v = values();
		J[] ret = new J[v.length];
		for (int i = 0; i < v.length;i++)
		{
			ret[i] = (J) v[i];
		}
		return ret;
	}
	
	public J get(String name)
	{
		if (isMap())
		{
			return mapValues.get(name);
		}
		return getJ(0).getJ(name);
	}
	

	public boolean contains(String name) {
		if (isMap())
		{
			return mapValues.containsKey(name);
		}
		if (arrayValues.size() == 0)
		{
			return false;
		}
		return getJ(0).contains(name);
	}
	
	public boolean containsValue(Object value) {
		if (isMap())
		{
			return false;
		}
		return arrayValues.contains(value);
	}
	

	public void remove(String name) {
		if (isMap())
		{
			mapValues.remove(name);
			return;
		}
		getJ(0).remove(name);
	}
	
	public void remove(int i) {
		arrayValues.remove(i);
	}
	
	public Object get(int index)
	{
		return arrayValues.get(index);
	}
	public Object get()
	{
		return arrayValues.get(0);
	}
	
	public J getJ(int index)
	{
		return (J)get(index);
	}
	
	public J getJ(String name)
	{
		return (J)get(name);
	}
	
	public String[] keys()
	{
		if (!isMap())return getJ(0).keys();
		String ret[] = new String[mapValues.size()];
		int i = 0;
		for (String k:mapValues.keySet())
		{
			ret[i] = k;
			i++;
		}
		return ret;
	}
	
	public boolean isMap()
	{
		return type == MAP;
	}

	/** True when this is a JSON array, as opposed to an object or a single value. A single value and a one element array otherwise read the same. */
	public boolean isArray()
	{
		return type == ARRAY && (arrayHint || arrayValues.size() != 1);
	}
	
	
	public int getInt()
	{
		return number(get(0)).intValue();
	}
	public BigDecimal getBigDecimal()
	{
		return bigDecimal(get(0));
	}
	public int getInt(int index)
	{
		return number(get(index)).intValue();
	}
	public float getFloat(int index)
	{
		return number(get(index)).floatValue();
	}
	public long getLong(int index)
	{
		return number(get(index)).longValue();
	}
	public BigDecimal getBigDecimal(int index)
	{
		return bigDecimal(get(index));
	}
	public String getString()
	{
		return (String)get(0);
	}
	
	public String getString(int index)
	{
		return (String)get(index);
	}
	
	public String getString(String name)
	{
		J j = get(name);
		if (j == null)return null;
		return (String)j.get(0);
	}

	public String getString(String name, String defaultValue)
	{
		if (!contains(name))return defaultValue;
		return getString(name);
	}
	
	public String getString(String name, int index)
	{
		return (String)get(name).get(index);
	}
	
	public int getInt(String name)
	{
		return number(get(name).get(0)).intValue();
	}
	
	public int getInt(String name,int index)
	{
		return number(get(name).get(index)).intValue();
	}
	
	public float getFloat(String name)
	{
		return number(get(name).get(0)).floatValue();
	}

	public float getFloat(String name, float defaultValue)
	{
		if (!contains(name))return defaultValue;
		return getFloat(name);
	}
	
	public long getLong(String name)
	{
		return number(get(name).get(0)).longValue();
	}

	public long getLong(String name, long defaultValue)
	{
		if (!contains(name))return defaultValue;
		return getLong(name);
	}
	
	public float getFloat(String name,int index)
	{
		return number(get(name).get(index)).floatValue();
	}
	
	public BigDecimal getBigDecimal(String name)
	{
		J j = get(name);
		if (j == null)return null;
		return bigDecimal(j.get(0));
	}

	public BigDecimal getBigDecimal(String name, BigDecimal defaultValue)
	{
		if (!contains(name))return defaultValue;
		return getBigDecimal(name);
	}
	
	public BigDecimal getBigDecimal(String name, int index)
	{
		return bigDecimal(get(name).get(index));
	}
	
	public boolean getBoolean(int index)
	{
		return (Boolean)get(index);
	}
	
	public Boolean getBoolean(String name,boolean nullVal)
	{
		if (!contains(name))return nullVal;
		return getBoolean(name);
	}
	
	public Boolean getBoolean(String name)
	{
		J j = get(name);
		if (j == null)return null;
		return (Boolean)j.get(0);
	}
	
	public boolean getBoolean(String name, int index)
	{
		return (Boolean)get(name).get(index);
	}
	
	public boolean getBoolean()
	{
		return (boolean)get(0);
	}
	
	public void add(Object v)
	{
		arrayValues.add(v);
	}
	
	public void add(int index,Object v)
	{
		arrayValues.add(index,v);
	}
	
	public void put(String key, Object v)
	{
		J value = null;
		if (v instanceof J)
		{
			value = (J) v;
			if (value.isMap())
			{
				value = J.A_INTERNAL(value);
			}
		}
		else
		{
			value = J.A_INTERNAL(v);
		}
		if (mapValues != null)
		{
			mapValues.put(key, value);	
		}
		else
		{
			getJ(0).put(key, value);
		}
	}

	public int getMapSize() {
		if (isMap())
		{
			return mapValues.size();
		}
		else
		{
			return getJ(0).getMapSize();
		}
	}
	
	public int getArraySize()
	{
		if (arrayValues == null) return 0;
		return arrayValues.size();
	}
	

	public static J fromInputStream(InputStream is) throws IOException {
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		int nRead;
		byte[] data = new byte[8192];

		while ((nRead = is.read(data, 0, data.length)) != -1) {
		  buffer.write(data, 0, nRead);
		}

		buffer.flush();
		String s = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
		return fromString(s);
	}

	public void write(OutputStream outputStream) throws IOException {
		outputStream.write(toString().getBytes(StandardCharsets.UTF_8));
	}

	public static J fromBytes(byte[] data) 
	{
		return fromString(new String(data, StandardCharsets.UTF_8));
	}

	public int[] getIntArray() {
		int[] ret = new int[getArraySize()];
		int i = 0;
		for (Object val: values())
		{
			ret[i] = number(val).intValue();
			i++;
		}	
		return ret;
	}
	
	public float[] getFloatArray() {
		float[] ret = new float[getArraySize()];
		int i = 0;
		for (Object val: values())
		{
			ret[i] = number(val).floatValue();
			i++;
		}	
		return ret;
	}
	
	public int[] getIntArray(String name)
	{
		return getJ(name).getIntArray();
	}
	
	public float[] getFloatArray(String name)
	{
		return getJ(name).getFloatArray();
	}

	public void set(int index, Object value) {
		arrayValues.set(index, value);
	}

	public Integer getInteger()
	{
		return getInteger(0);
	}
	public Integer getInteger(int index)
	{	
		Object value = get(index);
		if (value == null)return null;
		return Integer.valueOf(number(value).intValue());
	}
	
	public Integer getInteger(String name)
	{
		J j = get(name);
		if (j == null)return null;
		Object value =j.get(0);
		if (value == null)return null;
		return Integer.valueOf(number(value).intValue());
	}

	public Integer getInteger(String name, Integer defaultValue)
	{
		if (!contains(name))return defaultValue;
		return getInteger(name);
	}

	public void clearMap() {
		if (isMap())
		{
			mapValues.clear();
		}
		else 
		{
			getJ(0).clearMap();
		}
	}
	
	public void clearAarray() {
		arrayValues.clear();
	}

	private static boolean escaped(String s, int index)
	{
		int slashes = 0;
		for (int i = index - 1; i >= 0 && s.charAt(i) == '\\'; i--)
		{
			slashes++;
		}
		return slashes % 2 == 1;
	}

	private static String escape(String raw)
	{
		StringBuilder out = new StringBuilder(raw.length() + 8);
		for (int i = 0; i < raw.length(); i++)
		{
			char c = raw.charAt(i);
			switch (c)
			{
				case '"':
					out.append("\\\"");
					break;
				case '\\':
					out.append("\\\\");
					break;
				case '\b':
					out.append("\\b");
					break;
				case '\f':
					out.append("\\f");
					break;
				case '\n':
					out.append("\\n");
					break;
				case '\r':
					out.append("\\r");
					break;
				case '\t':
					out.append("\\t");
					break;
				default:
					if (c < 0x20)
					{
						out.append("\\u00");
						String hex = Integer.toHexString(c);
						if (hex.length() == 1)
						{
							out.append('0');
						}
						out.append(hex);
					}
					else
					{
						out.append(c);
					}
			}
		}
		return out.toString();
	}

	private static Number number(Object value)
	{
		if (value instanceof Number)
		{
			return (Number) value;
		}
		if (value == null)
		{
			throw new NullPointerException();
		}
		throw new ClassCastException(value.getClass().getName());
	}

	private static BigDecimal bigDecimal(Object value)
	{
		if (value == null || value instanceof BigDecimal)
		{
			return (BigDecimal) value;
		}
		if (value instanceof Integer)
		{
			return new BigDecimal((Integer) value);
		}
		if (value instanceof Long)
		{
			return BigDecimal.valueOf(((Long) value).longValue());
		}
		if (value instanceof Number)
		{
			return new BigDecimal(((Number) value).toString());
		}
		throw new ClassCastException(value.getClass().getName());
	}
}

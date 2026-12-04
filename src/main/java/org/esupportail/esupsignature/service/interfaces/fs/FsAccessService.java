/**
 * Licensed to EsupPortail under one or more contributor license
 * agreements. See the NOTICE file distributed with this work for
 * additional information regarding copyright ownership.
 *
 * EsupPortail licenses this file to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file except in
 * compliance with the License. You may obtain a copy of the License at:
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.esupportail.esupsignature.service.interfaces.fs;

import org.esupportail.esupsignature.exception.EsupSignatureFsException;

import java.io.InputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public abstract class FsAccessService implements AutoCloseable {

	private static final DateTimeFormatter FILE_NAME_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

	protected final String uri;

	protected FsAccessService(String uri) {
		this.uri = uri;
	}

	protected String getUniqueFilename(String filename, String indicator) {
		String uniqElt = FILE_NAME_DATE_FORMAT.format(LocalDateTime.now());
		int extensionIndex = filename.lastIndexOf(".");
		if (extensionIndex <= 0) {
			return filename + indicator + uniqElt;
		}

		String filenameWithoutExt = filename.substring(0, extensionIndex);
		String fileExtension = filename.substring(extensionIndex);

		return filenameWithoutExt + indicator + uniqElt + fileExtension;
	}

	@Override
	public abstract void close();

	protected abstract void open();

	public abstract void remove(FsFile fsFile) throws EsupSignatureFsException;

	public abstract List<FsFile> listFiles(String path) throws EsupSignatureFsException;

	public abstract void createURITree(String uri);

	public abstract FsFile getFileFromURI(String uri);

	public abstract boolean putFile(String dir, String filename, InputStream inputStream, UploadActionType uploadOption) throws EsupSignatureFsException;

	protected String getProtectedUri(String uri) {
		Pattern p = Pattern.compile("[^@]*:\\/\\/[^:]*:([^@]*)@.*?$");
		Matcher m = p.matcher(uri);
		StringBuffer sb = new StringBuffer();
		while (m.find()) {
			String protectedUri = m.group(0).replaceFirst(Pattern.quote(m.group(1)), "********");
			m.appendReplacement(sb, Matcher.quoteReplacement(protectedUri));
		}
		m.appendTail(sb);
		return sb.toString();
	}

}

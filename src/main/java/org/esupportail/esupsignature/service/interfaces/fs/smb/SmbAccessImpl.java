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
/**
 *
 */
package org.esupportail.esupsignature.service.interfaces.fs.smb;


import org.codelibs.jcifs.smb.CIFSContext;
import org.codelibs.jcifs.smb.CIFSException;
import org.codelibs.jcifs.smb.config.PropertyConfiguration;
import org.codelibs.jcifs.smb.context.BaseContext;
import org.codelibs.jcifs.smb.impl.*;
import org.esupportail.esupsignature.exception.EsupSignatureFsException;
import org.esupportail.esupsignature.service.interfaces.fs.FsAccessService;
import org.esupportail.esupsignature.service.interfaces.fs.FsFile;
import org.esupportail.esupsignature.service.interfaces.fs.UploadActionType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.FileCopyUtils;

import java.io.*;
import java.net.*;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Properties;

public class SmbAccessImpl extends FsAccessService {

	private static final Logger logger = LoggerFactory.getLogger(SmbAccessImpl.class);

    protected SmbFile root;

	private final String domain;

	private final String login;

	private final String password;

	protected boolean jcifsSynchronizeRootListing = false;

	/** CIFS properties */
	protected final Properties jcifsConfigProperties;
	
	protected CIFSContext cifsContext;

	public SmbAccessImpl(String uri, Properties jcifsConfigProperties, String login, String password, String domain) {
		super(uri);
		this.jcifsConfigProperties = jcifsConfigProperties;
		this.login = login;
		this.password = password;
		this.domain = domain;
	}

	@Override
	protected void open() {
		if(!this.isOpened()) {
            boolean opened = false;
            try {
                // Each service owns its context; the credentials wrapper delegates close to it.
                Properties properties = new Properties();
                if (jcifsConfigProperties != null) {
                    properties = jcifsConfigProperties;
                }
                cifsContext = new BaseContext(new PropertyConfiguration(properties));
                NtlmPasswordAuthenticator userAuthenticator = new NtlmPasswordAuthenticator(domain, login, password);
                cifsContext = cifsContext.withCredentials(userAuthenticator);
                root = new SmbFile(uri, cifsContext);
                opened = root.exists();
			} catch (MalformedURLException me) {
				logger.error(me.getMessage(), me);
			} catch (SmbAuthException e) {
				if (e.getNtStatus() == NtStatus.NT_STATUS_WRONG_PASSWORD) {
					logger.error("connect"+" : bad password ");
				} else if (e.getNtStatus() == NtStatus.NT_STATUS_LOGON_FAILURE) {
					logger.error("connect"+" : bad login " + login + " on domain " + domain);
				} else {
					logger.error("connect"+" : "+e);
				}
            } catch (CIFSException se) {
                logger.error("connect" + " : " + se);
            } finally {
                if (!opened) {
                    close();
                }
            }
        }
	}

    public boolean testConnection() throws IOException {
        Properties properties = new Properties(jcifsConfigProperties);
        properties.setProperty("jcifs.client.connTimeout", "1000");
        properties.setProperty("jcifs.client.soTimeout", "1000");
        properties.setProperty("jcifs.client.responseTimeout", "1000");
        properties.setProperty("jcifs.netbios.retryTimeout", "1000");
        CIFSContext context = new BaseContext(new PropertyConfiguration(properties));
        try {
            NtlmPasswordAuthenticator credentials = new NtlmPasswordAuthenticator(domain, login, password);
            try (SmbFile directory = new SmbFile(uri, context.withCredentials(credentials))) {
                return directory.isDirectory() && directory.canRead();
            }
        } finally {
            context.close();
        }
    }

	@Override
	public void close() {
        try {
            if (root != null) {
                root.close();
            }
        } finally {
            root = null;
            try {
                if (cifsContext != null) {
                    cifsContext.close();
                }
            } catch (CIFSException e) {
                logger.error(e.getMessage(), e);
            } finally {
                cifsContext = null;
            }
        }
	}

	/**
	 * @return
	 */
	private boolean isOpened() {
		return (this.root != null) ;
	}

	private SmbFile cd(String path) {
		try {
			this.open();
			if (path == null || path.length() == 0) {
				return root;
			}
			SmbFile smbFile = getSmbFileFromPath(path);
			if(smbFile.exists()) {
				return smbFile;
			}
		} catch (Exception e) {
			logger.error("unable to open : " + path, e);
		}
		return null;
	}

	private SmbFile getSmbFileFromPath(String path) throws URISyntaxException, MalformedURLException, UnsupportedEncodingException {
		SmbFile smbFile;
		int pos = path.lastIndexOf('/') + 1;
		String path2 = path.substring(0, pos) + URLEncoder.encode(path.substring(pos), "UTF-8");
		URI uri = new URI(path2);

//		URI uri = new URI(path.replace(" ", "%20"));
		if(uri.getScheme() != null && uri.getScheme().equals("smb")) {
			smbFile = new SmbFile(path, cifsContext);
		} else {
			smbFile = new SmbFile(this.uri + path, cifsContext);
		}
		return smbFile;
	}

	@Override
	public void remove(FsFile fsFile) throws EsupSignatureFsException {
		logger.info("removing file " + fsFile.getPath() + "/" + fsFile.getName());
		SmbFile file;
		try {
			file = cd(fsFile.getPath() + "/" + fsFile.getName());
			file.delete();
		} catch (SmbException e) {
			logger.info("can't delete file because of SmbException : " + e.getMessage());
			throw new EsupSignatureFsException(e.getMessage());
		}
	}

	@Override
	public void createURITree(String uri ) {
		if(getFileFromURI(uri) == null) {
			String parent = uri.substring(0, uri.lastIndexOf("/"));
			if(getFileFromURI(parent) == null){
				createURITree(parent);
			}
			createFile(parent, uri.substring(uri.lastIndexOf("/")), "folder");
		} else {
			logger.debug(uri + " already exist");
		}
	}

	private String createFile(String parentPath, String title, String type) {
		try {
			String ppath = parentPath;
			URI uri = new URI(parentPath);
			SmbFile newFile;
			if(uri.getScheme().equals("smb")) {
				newFile = new SmbFile(parentPath + "/" + title, cifsContext);
			} else {
				if (!ppath.isEmpty() && !ppath.endsWith("/")) {
					ppath = ppath + "/";
				}
				newFile = new SmbFile(root.getPath() + ppath + title, cifsContext);
			}
			open();
			logger.info("newFile : " + newFile);
			if ("folder".equals(type)) {
				newFile.mkdir();
				logger.info("folder " + title + " created");
			} else {
				newFile.createNewFile();
				logger.info("file " + title + " created");
			}
			String path = newFile.getPath();
			return path;
		} catch (SmbException e) {
			logger.info("can't create file because of SmbException : " + e.getMessage());
		} catch (MalformedURLException e) {
			logger.error("problem in creation file that must not occur. " +  e.getMessage(), e);
		} catch (URISyntaxException e) {
			logger.info("bad uri : " + e.getMessage());
		}
		return null;
	}

	@Override
	public FsFile getFileFromURI(String uri) {
		try {
			open();
			SmbFile smbFile = new SmbFile(uri, cifsContext);
			if(smbFile.exists()) {
				if(smbFile.isFile()) {
					return toFsFile(smbFile, uri);
				} else {
					return new FsFile(uri);
				}
			}
		} catch (SmbException e) {
			logger.warn("can't download file : " + e.getMessage(), e);
		} catch (IOException e) {
			logger.error("problem in downloading file." +  e.getMessage(), e);
		}
		return null;
	}

	@Override
	public boolean putFile(String dir, String filename, InputStream inputStream, UploadActionType uploadOption) {
		boolean success = false;
		SmbFile newFile = null;
		try {
			open();
			URI uri = new URI(dir.replace(" ", "%20")).normalize();
			filename = filename.replace("\n", "").replace("\r", "");
			if(uri.getScheme().equals("smb")) {
				newFile = new SmbFile(dir + "/" + filename, cifsContext);
			}
			else {
				SmbFile folder = cd(dir);
				newFile = new SmbFile(folder.getCanonicalPath() + filename, cifsContext);
			}
			if (newFile.exists()) {
				switch (uploadOption) {
				case ERROR :
					throw new EsupSignatureFsException("unable to put file " + filename + " in " + dir);
				case OVERRIDE :
					newFile.delete();
					break;
				case RENAME_NEW :
					newFile.close();
					newFile = new SmbFile(newFile.getParent() + this.getUniqueFilename(filename, "-new-"), cifsContext);
					break;
				case RENAME_OLD :
					newFile.renameTo(new SmbFile(newFile.getParent() + this.getUniqueFilename(filename, "-old-"), cifsContext));
					break;
				}
			}
			newFile.createNewFile();
			OutputStream outstr = newFile.getOutputStream();
			FileCopyUtils.copy(inputStream, outstr);
			success = true;
		} catch (SmbException e) {
			logger.info("can't upload file : " + e.getMessage(), e);
		} catch (IOException e) {
			logger.warn("can't upload file : " + e.getMessage(), e);
		} catch (Exception e) {
			logger.error("put file error", e);
		}
		
		if(!success && newFile != null) {	
			try {
				newFile.delete();
				logger.debug("delete corrupted file after bad upload ok ...");
			} catch(Exception e) {
				logger.debug("can't delete corrupted file after bad upload " + e.getMessage());
			}
		}
		return success;
	}

	public List<FsFile> listFiles(String url) throws EsupSignatureFsException {
		List<FsFile> fsFiles = new ArrayList<>();
		try {
			SmbFile resource = cd(url);		
			if(jcifsSynchronizeRootListing && this.root.equals(resource)) {
				synchronized (this.root.getCanonicalPath()) {
					for(SmbFile smbFile : resource.listFiles()) {
						fsFiles.add(toFsFile(smbFile, url));
					}
				}
			} else {
				for(SmbFile smbFile : resource.listFiles()) {
					if(!smbFile.isDirectory()) {
						fsFiles.add(toFsFile(smbFile, url));
					}
				}
			}
		} catch (Exception e) {
			throw new EsupSignatureFsException(e.getMessage(), e);
		}
		return fsFiles;
	}
	
	private FsFile toFsFile(SmbFile smbFile, String path) throws IOException {
		String name = smbFile.getName();
		Date createDate = new Date(smbFile.getDate());
		byte[] content;
		try (InputStream inputStream = smbFile.getInputStream()) {
			content = inputStream.readAllBytes();
		} finally {
			smbFile.close();
		}
		FsFile fsFile = new FsFile(new ByteArrayInputStream(content), name, URLConnection.guessContentTypeFromName(name));
		fsFile.setPath(path);
		fsFile.setCreateDate(createDate);
		return fsFile;
	}

}

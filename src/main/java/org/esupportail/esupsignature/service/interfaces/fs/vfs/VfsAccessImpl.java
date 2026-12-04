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
package org.esupportail.esupsignature.service.interfaces.fs.vfs;

import org.apache.commons.vfs2.*;
import org.apache.commons.vfs2.provider.ftp.FtpFileSystemConfigBuilder;
import org.apache.commons.vfs2.provider.sftp.SftpFileSystemConfigBuilder;
import org.esupportail.esupsignature.exception.EsupSignatureFsException;
import org.esupportail.esupsignature.service.interfaces.fs.FsAccessService;
import org.esupportail.esupsignature.service.interfaces.fs.FsFile;
import org.esupportail.esupsignature.service.interfaces.fs.UploadActionType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.FileCopyUtils;

import java.time.Duration;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;

public class VfsAccessImpl extends FsAccessService {

	private static final Logger logger = LoggerFactory.getLogger(VfsAccessImpl.class);

	protected FileSystemManager fsManager;

	protected FileObject root;

	protected final boolean sftpSetUserDirIsRoot = false;

    protected final boolean strictHostKeyChecking = true;

    protected final String ftpControlEncoding = "UTF-8";
    
    // we setup ftpPassiveMode to true by default ...
	protected final boolean ftpPassiveMode = true;

	public VfsAccessImpl(String uri) {
		super(uri);
	}

    private FileObject open(String uri) {
        try {
            fsManager = VFS.getManager();
            return fsManager.resolveFile(uri, fileSystemOptions());
        } catch (FileSystemException e) {
            logger.error("unable to open with vfs", e);
            return null;
        } catch (IllegalArgumentException e) {
            logger.error("unable to open with vfs " + uri);
            return null;
        }
    }

    public boolean testConnection() throws FileSystemException {
        if (uri.isBlank()) {
            return false;
        }
        FileSystemOptions options = fileSystemOptions();
        Duration timeout = Duration.ofSeconds(1);
        SftpFileSystemConfigBuilder.getInstance().setConnectTimeout(options, timeout);
        SftpFileSystemConfigBuilder.getInstance().setSessionTimeout(options, timeout);
        FtpFileSystemConfigBuilder.getInstance().setConnectTimeout(options, timeout);
        FtpFileSystemConfigBuilder.getInstance().setSoTimeout(options, timeout);
        try (FileObject directory = VFS.getManager().resolveFile(uri, options)) {
            directory.refresh();
            return directory.isFolder() && directory.isReadable();
        }
    }

    private FileSystemOptions fileSystemOptions() throws FileSystemException {
        FileSystemOptions fsOptions = new FileSystemOptions();

        if ( ftpControlEncoding != null )
            FtpFileSystemConfigBuilder.getInstance().setControlEncoding(fsOptions, ftpControlEncoding);

        if(sftpSetUserDirIsRoot) {
            SftpFileSystemConfigBuilder.getInstance().setUserDirIsRoot(fsOptions, true);
            FtpFileSystemConfigBuilder.getInstance().setUserDirIsRoot(fsOptions, true);
        } else {
            SftpFileSystemConfigBuilder.getInstance().setUserDirIsRoot(fsOptions, false);
            FtpFileSystemConfigBuilder.getInstance().setUserDirIsRoot(fsOptions, false);
        }

        if(!strictHostKeyChecking) {
            SftpFileSystemConfigBuilder.getInstance().setStrictHostKeyChecking(fsOptions, "no");
        }

        FtpFileSystemConfigBuilder.getInstance().setPassiveMode(fsOptions, ftpPassiveMode);

        return fsOptions;
    }

    @Override
    protected void open() {
        if(!isOpened()) {
            root = open(uri);
		}
	}

	@Override
	public void close() {
		FileSystem fs = null;
		if(this.root != null) {
			fs = this.root.getFileSystem();
			this.fsManager.closeFileSystem(fs);
			this.root = null;
		}
	}

    private boolean useStatefulFilesystem(String uri) {
        return !uri.startsWith("sftp://") && !uri.startsWith("ftp://");
    }

    private void mayClose(String uri, FileObject o) {
        if (!useStatefulFilesystem(uri)) {
            try {
                VFS.getManager().closeFileSystem(o.getFileSystem());
            } catch (FileSystemException e) {
                logger.error("unable to close vfs", e);
            }
        }
    }

	protected boolean isOpened() {
		return (root != null);
	}

	private FileObject cd(String path) {
		FileObject returnValue = null;
		try {
			this.open();
			if (path == null || path.length() == 0) {
				returnValue = root; 
			} else {
				returnValue = open(path);
			}
			returnValue.refresh();
		} catch(FileSystemException e) {
			logger.error("unable to open directory", e);
		}
		return returnValue;
	}
	
	@Override
	public List<FsFile> listFiles(String url) throws EsupSignatureFsException {
		List<FsFile> fsFiles = new ArrayList<>();
		FileObject resource = cd(url);
		try {
			if(resource.isFolder()){
				for(FileObject fileObject : resource.getChildren()) {
					if(fileObject.isFile()) {
						FsFile fsFile = toFsFile(fileObject);
						fsFile.setPath(url);
						fsFiles.add(fsFile);
					}
				}
			} else {
				throw new EsupSignatureFsException("folder not exist");
			}

		} catch (IOException e) {
			throw new EsupSignatureFsException(e.getMessage(), e);
		} finally {
			mayClose(url, resource);
		}
		return fsFiles;
	}
	
	@Override
	public void remove(FsFile fsFile) throws EsupSignatureFsException {
		logger.info("removing file on vfs " + super.getProtectedUri(fsFile.getPath()) + "/" + fsFile.getName());
		FileObject file;
		try {
			file = cd(fsFile.getPath() + "/" + fsFile.getName());
			file.delete();
		} catch (Exception e) {
			throw new EsupSignatureFsException("unable to delete file", e);
		}
		logger.debug("remove file " + fsFile.getPath() + fsFile.getName());
	}

	private String createFile(String parentPath, String title, String type) {
		FileObject parent = null;
		try {
			parent = cd(parentPath);
			FileObject child = parent.resolveFile(title);
			if (!child.exists()) {
				if ("folder".equals(type)) {
					child.createFolder();
					logger.info("folder " + title + " created");
				} else {
					child.createFile();
					logger.info("file " + title + " created");
				}
				return child.getName().getPath();
			} else {
				logger.debug("file " + title + " already exists !");
			}
		} catch (FileSystemException e) {
			logger.info("can't create file because of FileSystemException : "
					+ e.getMessage(), e);
		} finally {
			if (parent != null) {
				mayClose(parentPath, parent);
			}
		}
		return null;
	}

	@Override
	public void createURITree(String uri) {
		String parent = "/";
		try {
			URI pathUri =new URI(uri);
			if(pathUri.getScheme() != null) {
				parent = pathUri.getScheme() + "://" + pathUri.getAuthority() + "/";
			}
			List<String> tree = List.of(pathUri.getPath().split("/"));
			for(String folder : tree) {
				if (folder.isEmpty()) {
					continue;
				}
				String folderUri = parent + folder;
				if (!checkFolder(folderUri)) {
					logger.info("create non existing folders : " + folder);
					createFile(parent, folder, "folder");
				}
				parent = folderUri + "/";
			}

		} catch (URISyntaxException e) {
			logger.error("unable to create uri tree", e);
		}
	}

	private FsFile getFile(String dir) {
		FileObject fileObject = null;
		try {
			fileObject = cd(dir);
			return toFsFile(fileObject);
		} catch (IOException e) {
			logger.warn("can't download file : " + e.getMessage(), e);
		} finally {
			if (fileObject != null) {
				mayClose(dir, fileObject);
			}
		}
		return null;
	}

	private FsFile toFsFile(FileObject fileObject) throws IOException {
		FsFile fsFile = new FsFile();
		fsFile.setName(fileObject.getName().getBaseName());
		fsFile.setContentType(fileObject.getContent().getContentInfo().getContentType());
		try (InputStream inputStream = fileObject.getContent().getInputStream()) {
			fsFile.setInputStream(new ByteArrayInputStream(inputStream.readAllBytes()));
		}
		//TODO recup creator + date
		return fsFile;
	}
	
	@Override
	public boolean putFile(String dir, String filename, InputStream inputStream, UploadActionType uploadOption) throws EsupSignatureFsException {
		boolean success = false;
		FileObject newFile = null;
		try {
			FileObject folder = cd(dir);
			newFile = folder.resolveFile(filename);
			if (newFile.exists()) {
				switch (uploadOption) {
				case ERROR :
					throw new EsupSignatureFsException("unable to put file" + filename + " in " + dir);
				case OVERRIDE :
					newFile.delete();
					break;
				case RENAME_NEW :
					newFile = folder.resolveFile(this.getUniqueFilename(filename, "-new-"));	
					break;		 		
				case RENAME_OLD :
					newFile.moveTo(folder.resolveFile(this.getUniqueFilename(filename, "-old-")));
					break;
				}
			}
			newFile.createFile();
			OutputStream outstr = newFile.getContent().getOutputStream();
			FileCopyUtils.copy(inputStream, outstr);
			mayClose(dir, folder);
			success = true;
		} catch (FileSystemException e) {
			logger.info("can't upload file : " + e.getMessage(), e);
		} catch (IOException e) {
			logger.warn("can't upload file : " + e.getMessage(), e);
		}
		
		if(!success && newFile != null) {
			// problem when uploading the file -> the file uploaded is corrupted
			// best is to delete it
			try {
				newFile.delete();
				logger.debug("delete corrupted file after bad upload ok ...");
			} catch(Exception e) {
				logger.debug("can't delete corrupted file after bad upload " + e.getMessage());
			}
		}
		
		return success;
	}

	private boolean checkFolder(String path) {
		FileObject fileObject = cd(path);
		try {
			return fileObject.isFolder();
		} catch (FileSystemException e) {
			logger.warn("erorr on folder ", e);
		} finally {
			if (fileObject != null) {
				mayClose(path, fileObject);
			}
		}
		return false;
	}

	@Override
	public FsFile getFileFromURI(String uri) {
		return getFile(uri);
	}

}
